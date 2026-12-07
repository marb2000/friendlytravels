/**
 * AI Logic Cloud Triggers for FriendlyTravels.
 *
 * Cloud Triggers run inside Firebase AI Logic before and after every Gemini call.
 * Free users get three trips. Paid users (custom claim plan: "paid") are
 * unlimited. The check runs on the server before any tokens are spent.
 */
import { initializeApp, getApps } from "firebase-admin/app";
import { getAuth, Auth } from "firebase-admin/auth";
import { getFirestore, Firestore, FieldValue } from "firebase-admin/firestore";
import { logger } from "firebase-functions";
import {
  afterGenerateContent,
  beforeGenerateContent,
  HttpsError,
  AIBlockingEvent,
  BeforeGenerateContentData,
  AfterGenerateContentData,
} from "firebase-functions/v2/ai";
import { onCall, HttpsError as HttpsCallableError } from "firebase-functions/v2/https";

if (getApps().length === 0) {
  initializeApp();
}

export const FREE_TRIPS = 3;

/**
 * Handler for beforeGenerateContent Cloud Trigger.
 * Validates user authentication and enforces free-tier quotas.
 */
export async function handleEnforcePlan(
  event: AIBlockingEvent<BeforeGenerateContentData>,
  firestore: Firestore = getFirestore()
): Promise<void> {
  // Authenticated-users mode already rejects signed-out calls, but enforce explicitly.
  if (event.authType !== "app_user" || !event.authId) {
    logger.warn("Unauthenticated AI request rejected", { authType: event.authType });
    throw new HttpsError("unauthenticated", "Sign in to plan a trip.");
  }

  // Paid / Pro users: allow the request through unlimited.
  if (event.authClaims?.plan === "paid") {
    logger.info("Paid user trip allowed", {
      uid: event.authId,
      model: event.data.model,
      template: event.data.template?.templateName,
    });
    return;
  }

  // TTS read-aloud calls (`travel-tts` / `*-tts` models) do not consume free trip credits.
  const isTtsCall =
    event.data.model?.includes("-tts") ||
    event.data.template?.templateName?.endsWith("/travel-tts");
  if (isTtsCall) {
    logger.info("TTS read-aloud allowed without consuming trip quota", {
      uid: event.authId,
      model: event.data.model,
      template: event.data.template?.templateName,
    });
    return;
  }

  // Free users: count this request atomically and enforce the free tier ceiling.
  const ref = firestore.doc(`usage/${event.authId}`);
  const used = await firestore.runTransaction(async (tx) => {
    const snapshot = await tx.get(ref);
    const currentTrips = snapshot.data()?.trips ?? 0;
    const nextTrips = currentTrips + 1;
    tx.set(
      ref,
      {
        trips: nextTrips,
        lastRequestedAt: FieldValue.serverTimestamp(),
        updatedAt: FieldValue.serverTimestamp(),
      },
      { merge: true }
    );
    return nextTrips;
  });

  if (used > FREE_TRIPS) {
    logger.warn("Free tier quota exhausted", { uid: event.authId, used, limit: FREE_TRIPS });
    throw new HttpsError(
      "permission-denied",
      `You've planned your ${FREE_TRIPS} free trips. Upgrade to FriendlyTravels Pro for unlimited planning.`,
      { reason: "FREE_TIER_EXHAUSTED", freeTrips: FREE_TRIPS, usedTrips: used }
    );
  }

  logger.info("Free trip allowed", {
    uid: event.authId,
    used,
    remaining: FREE_TRIPS - used,
    model: event.data.model,
    template: event.data.template?.templateName,
  });
}

/**
 * Handler for afterGenerateContent Cloud Trigger.
 * Records token consumption and audit metadata.
 */
export async function handleRecordUsage(
  event: AIBlockingEvent<AfterGenerateContentData>,
  firestore: Firestore = getFirestore()
): Promise<void> {
  const usage = event.data.response?.usageMetadata;
  const totalTokens = usage?.totalTokenCount ?? 0;
  const promptTokens = usage?.promptTokenCount ?? 0;
  const candidateTokens = usage?.candidatesTokenCount ?? 0;
  const plan = event.authClaims?.plan ?? "free";

  logger.info("AI Generation completed", {
    uid: event.authId,
    plan,
    model: event.data.model,
    template: event.data.template?.templateName ?? "raw-prompt",
    api: event.data.api,
    totalTokens,
    promptTokens,
    candidateTokens,
  });

  if (event.authId) {
    try {
      const ref = firestore.doc(`usage/${event.authId}`);
      await ref.set(
        {
          totalTokens: FieldValue.increment(totalTokens),
          lastTotalTokens: totalTokens,
          lastPromptTokens: promptTokens,
          lastCandidateTokens: candidateTokens,
          lastModel: event.data.model,
          lastTemplate: event.data.template?.templateName ?? null,
          lastGeneratedAt: FieldValue.serverTimestamp(),
        },
        { merge: true }
      );
    } catch (err) {
      logger.error("Failed to update usage metadata in Firestore", { uid: event.authId, err });
    }
  }
}

/**
 * Handler for setPlan callable function.
 * Sets custom user claims in Firebase Auth for plan upgrades/resets.
 */
export async function handleSetPlan(
  data: { plan: "paid" | "free"; resetTrips?: boolean },
  authContext?: { uid?: string },
  authInstance: Auth = getAuth(),
  firestore: Firestore = getFirestore()
): Promise<{ success: boolean; uid: string; plan: string }> {
  if (!authContext?.uid) {
    throw new HttpsCallableError("unauthenticated", "User must be authenticated.");
  }

  const uid = authContext.uid;
  const targetPlan = data.plan === "paid" ? "paid" : "free";

  // Set custom user claims in Firebase Auth
  await authInstance.setCustomUserClaims(uid, { plan: targetPlan });

  // Optionally reset trip usage when reverting to free for testing
  if (targetPlan === "free" && data.resetTrips) {
    const ref = firestore.doc(`usage/${uid}`);
    await ref.set({ trips: 0, updatedAt: FieldValue.serverTimestamp() }, { merge: true });
  }

  logger.info("User plan updated", { uid, plan: targetPlan });
  return { success: true, uid, plan: targetPlan };
}

// Export Cloud Triggers
export const enforcePlan = beforeGenerateContent((event) => handleEnforcePlan(event));
export const recordUsage = afterGenerateContent((event) => handleRecordUsage(event));
export const setPlan = onCall<{ plan: "paid" | "free"; resetTrips?: boolean }>((request) =>
  handleSetPlan(request.data, request.auth, getAuth(), getFirestore())
);
