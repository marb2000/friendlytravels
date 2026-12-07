import { test, describe } from "node:test";
import assert from "node:assert/strict";
import {
  handleEnforcePlan,
  handleRecordUsage,
  handleSetPlan,
  FREE_TRIPS,
} from "../index";
import { HttpsError } from "firebase-functions/v2/ai";
import { HttpsError as HttpsCallableError } from "firebase-functions/v2/https";

// Create in-memory mock Firestore
function createMockFirestore(initialData: Record<string, any> = {}) {
  const store = new Map<string, any>(Object.entries(initialData));

  return {
    store,
    doc(path: string) {
      return {
        path,
        async get() {
          const data = store.get(path);
          return {
            exists: !!data,
            data: () => data,
          };
        },
        async set(data: any, options?: { merge?: boolean }) {
          if (options?.merge && store.has(path)) {
            store.set(path, { ...store.get(path), ...data });
          } else {
            store.set(path, data);
          }
        },
      };
    },
    async runTransaction(updateFn: (tx: any) => Promise<any>) {
      const tx = {
        get: async (ref: any) => ref.get(),
        set: (ref: any, data: any, options?: any) => {
          if (options?.merge && store.has(ref.path)) {
            store.set(ref.path, { ...store.get(ref.path), ...data });
          } else {
            store.set(ref.path, data);
          }
        },
      };
      return await updateFn(tx);
    },
  } as any;
}

// Create in-memory mock Auth
function createMockAuth() {
  const claimsStore = new Map<string, any>();
  return {
    claimsStore,
    async setCustomUserClaims(uid: string, claims: any) {
      claimsStore.set(uid, claims);
    },
  } as any;
}

describe("Firebase AI Logic Cloud Triggers", () => {
  describe("enforcePlan (beforeGenerateContent)", () => {
    test("rejects unauthenticated requests", async () => {
      const event: any = {
        authType: "unauthenticated",
        authId: undefined,
        data: {
          model: "gemini-4-hydrogen",
          api: "google.cloud.aiplatform.v1beta1",
          template: { templateName: "travel-assistant" },
          request: {},
        },
      };

      await assert.rejects(
        async () => {
          await handleEnforcePlan(event, createMockFirestore());
        },
        (err: any) => {
          assert.ok(err instanceof HttpsError);
          assert.strictEqual(err.code, "unauthenticated");
          assert.strictEqual(err.message, "Sign in to plan a trip.");
          return true;
        }
      );
    });

    test("allows paid / pro users without quota checks", async () => {
      const mockDb = createMockFirestore();
      const event: any = {
        authType: "app_user",
        authId: "user-paid-123",
        authClaims: { plan: "paid" },
        data: {
          model: "gemini-4-hydrogen",
          api: "google.cloud.aiplatform.v1beta1",
          template: { templateName: "travel-assistant" },
          request: {},
        },
      };

      await handleEnforcePlan(event, mockDb);
      assert.strictEqual(mockDb.store.size, 0); // Did not need to touch usage store
    });

    test("allows free users when under free trip limit", async () => {
      const mockDb = createMockFirestore({ "usage/user-free-1": { trips: 1 } });
      const event: any = {
        authType: "app_user",
        authId: "user-free-1",
        authClaims: { plan: "free" },
        data: {
          model: "gemini-4-hydrogen",
          api: "google.cloud.aiplatform.v1beta1",
          template: { templateName: "travel-assistant" },
          request: {},
        },
      };

      await handleEnforcePlan(event, mockDb);
      const updated = mockDb.store.get("usage/user-free-1");
      assert.strictEqual(updated.trips, 2);
    });

    test("allows TTS read-aloud calls without consuming free trip quota", async () => {
      const mockDb = createMockFirestore({ "usage/user-tts-1": { trips: 3 } });
      const event: any = {
        authType: "app_user",
        authId: "user-tts-1",
        authClaims: { plan: "free" },
        data: {
          model: "projects/demo/locations/global/publishers/google/models/gemini-3.8-flash-tts",
          api: "google.cloud.aiplatform.v1beta1",
          template: { templateName: "projects/demo/templates/travel-tts" },
          request: {},
        },
      };

      await handleEnforcePlan(event, mockDb);
      assert.strictEqual(mockDb.store.get("usage/user-tts-1").trips, 3);
    });

    test("blocks free users when exceeding free trip limit (trip > 3)", async () => {
      const mockDb = createMockFirestore({ "usage/user-free-2": { trips: 3 } });
      const event: any = {
        authType: "app_user",
        authId: "user-free-2",
        authClaims: { plan: "free" },
        data: {
          model: "gemini-4-hydrogen",
          api: "google.cloud.aiplatform.v1beta1",
          template: { templateName: "travel-assistant" },
          request: {},
        },
      };

      await assert.rejects(
        async () => {
          await handleEnforcePlan(event, mockDb);
        },
        (err: any) => {
          assert.ok(err instanceof HttpsError);
          assert.strictEqual(err.code, "permission-denied");
          assert.match(err.message, /planned your 3 free trips/);
          return true;
        }
      );

      // Usage was incremented to 4
      assert.strictEqual(mockDb.store.get("usage/user-free-2").trips, 4);
    });
  });

  describe("recordUsage (afterGenerateContent)", () => {
    test("records token usage and metadata in Firestore", async () => {
      const mockDb = createMockFirestore();
      const uid = "user-usage-test";

      const event: any = {
        authType: "app_user",
        authId: uid,
        authClaims: { plan: "free" },
        data: {
          model: "gemini-4-hydrogen",
          api: "google.cloud.aiplatform.v1beta1",
          template: { templateName: "travel-assistant" },
          request: {},
          response: {
            usageMetadata: {
              totalTokenCount: 142,
              promptTokenCount: 35,
              candidatesTokenCount: 107,
            },
          },
        },
      };

      await handleRecordUsage(event, mockDb);

      const saved = mockDb.store.get(`usage/${uid}`);
      assert.strictEqual(saved.lastTotalTokens, 142);
      assert.strictEqual(saved.lastPromptTokens, 35);
      assert.strictEqual(saved.lastCandidateTokens, 107);
      assert.strictEqual(saved.lastModel, "gemini-4-hydrogen");
      assert.strictEqual(saved.lastTemplate, "travel-assistant");
    });
  });

  describe("setPlan (onCall)", () => {
    test("rejects unauthenticated requests", async () => {
      await assert.rejects(
        async () => {
          await handleSetPlan({ plan: "paid" }, undefined, createMockAuth(), createMockFirestore());
        },
        (err: any) => {
          assert.ok(err instanceof HttpsCallableError);
          assert.strictEqual(err.code, "unauthenticated");
          return true;
        }
      );
    });

    test("sets custom user claims to paid", async () => {
      const mockAuth = createMockAuth();
      const mockDb = createMockFirestore();
      const uid = "user-plan-test";

      const res = await handleSetPlan({ plan: "paid" }, { uid }, mockAuth, mockDb);
      assert.deepStrictEqual(res, { success: true, uid, plan: "paid" });
      assert.deepStrictEqual(mockAuth.claimsStore.get(uid), { plan: "paid" });
    });

    test("reverts to free and resets trips counter when requested", async () => {
      const mockAuth = createMockAuth();
      const mockDb = createMockFirestore({ "usage/user-reset-test": { trips: 4 } });
      const uid = "user-reset-test";

      const res = await handleSetPlan({ plan: "free", resetTrips: true }, { uid }, mockAuth, mockDb);
      assert.deepStrictEqual(res, { success: true, uid, plan: "free" });
      assert.deepStrictEqual(mockAuth.claimsStore.get(uid), { plan: "free" });
      assert.strictEqual(mockDb.store.get(`usage/${uid}`).trips, 0);
    });
  });
});
