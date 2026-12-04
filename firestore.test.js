const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ALICE_UID = "alice_123";
const BOB_UID = "bob_456";
const ADMIN_UID = "admin_001";

const [emulatorHost, emulatorPortStr] = (process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085").split(":");
const emulatorPort = parseInt(emulatorPortStr, 10);

before(async () => {
  const rules = fs.readFileSync("./firestore.rules", "utf8");
  testEnv = await initializeTestEnvironment({
    projectId: PROJECT_ID,
    firestore: {
      rules,
      host: emulatorHost,
      port: emulatorPort,
    },
  });
});

after(async () => {
  if (testEnv) {
    await testEnv.cleanup();
  }
});

beforeEach(async () => {
  if (testEnv) {
    await testEnv.clearFirestore();
  }
});

test("Unauthenticated user cannot read or write any collection", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  const past = new Date(Date.now() - 2000);
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).get());
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).collection("savedPlaces").get());
  await assertFails(unauthDb.collection("communityReports").where("status", "in", ["OPEN", "VERIFIED"]).get());
  await assertFails(
    unauthDb.collection("users").doc(ALICE_UID).set({
      userId: ALICE_UID,
      displayName: "Hacker",
      preferredTheme: "DARK",
      preferredMapProvider: "DARK_VECTOR",
      distanceUnit: "KM",
      aiMemoryEnabled: true,
      role: "USER",
      createdAt: past,
      updatedAt: past,
    })
  );
});

test("User profile enforces ownership, prevents self-assigned admin role, and blocks PII leaks", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const past = new Date(Date.now() - 5000);

  // Reject role escalation on create
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).set({
      userId: ALICE_UID,
      displayName: "Alice",
      email: "alice@example.com",
      preferredTheme: "DARK",
      preferredMapProvider: "DARK_VECTOR",
      distanceUnit: "KM",
      aiMemoryEnabled: true,
      role: "ADMIN",
      createdAt: past,
      updatedAt: past,
    })
  );

  // Valid create succeeds
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).set({
      userId: ALICE_UID,
      displayName: "Alice",
      email: "alice@example.com",
      preferredTheme: "DARK",
      preferredMapProvider: "DARK_VECTOR",
      distanceUnit: "KM",
      aiMemoryEnabled: true,
      role: "USER",
      createdAt: past,
      updatedAt: past,
    })
  );

  // Bob cannot read Alice's PII profile or list users
  await assertFails(bobDb.collection("users").doc(ALICE_UID).get());
  await assertFails(bobDb.collection("users").get());

  // Alice can update preferences but cannot change role or createdAt
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).update({
      preferredMapProvider: "SATELLITE",
      updatedAt: new Date(Date.now() - 1000),
    })
  );
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      role: "ADMIN",
      updatedAt: new Date(Date.now() - 500),
    })
  );
});

test("SavedPlaces subcollection enforces owner isolation and rejects @DocumentId id field", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const past = new Date(Date.now() - 5000);

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("savedPlaces").doc("place_1").set({
      userId: ALICE_UID,
      name: "Tokyo Tower",
      category: "Attractions",
      address: "Minato City, Tokyo",
      latitude: 35.6586,
      longitude: 139.7454,
      collectionName: "Expeditions",
      notes: "Observation deck",
      createdAt: past,
      updatedAt: past,
    })
  );

  // Reject extra @DocumentId 'id' field
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("savedPlaces").doc("place_2").set({
      id: "place_2",
      userId: ALICE_UID,
      name: "Bad Payload",
      category: "Parks",
      address: "Nowhere",
      latitude: 0,
      longitude: 0,
      collectionName: "Favorites",
      notes: "",
      createdAt: past,
      updatedAt: past,
    })
  );

  // Owner list succeeds; cross-user read/list fails
  await assertSucceeds(aliceDb.collection("users").doc(ALICE_UID).collection("savedPlaces").get());
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("savedPlaces").get());
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("savedPlaces").doc("place_1").get());
});

test("ShareSessions enforces filtered queries and privacy when deactivated", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const past = new Date(Date.now() - 5000);

  await assertSucceeds(
    aliceDb.collection("shareSessions").doc("sess_1").set({
      ownerId: ALICE_UID,
      ownerName: "Alice",
      label: "Evening Commute",
      latitude: 37.7749,
      longitude: -122.4194,
      active: true,
      expiresAtEpochMs: Date.now() + 3600000,
      createdAt: past,
      updatedAt: past,
    })
  );

  // Unfiltered list fails; owner-filtered list succeeds
  await assertFails(aliceDb.collection("shareSessions").get());
  await assertSucceeds(aliceDb.collection("shareSessions").where("ownerId", "==", ALICE_UID).get());

  // Bob can get an active shared session directly by ID, but cannot list or mutate it
  await assertSucceeds(bobDb.collection("shareSessions").doc("sess_1").get());
  await assertFails(bobDb.collection("shareSessions").where("ownerId", "==", ALICE_UID).get());
  await assertFails(bobDb.collection("shareSessions").doc("sess_1").update({ active: false }));

  // Alice stops sharing; Bob can no longer get it
  await assertSucceeds(
    aliceDb.collection("shareSessions").doc("sess_1").update({
      active: false,
      updatedAt: new Date(Date.now() - 1000),
    })
  );
  await assertFails(bobDb.collection("shareSessions").doc("sess_1").get());
});

test("CommunityReports and Admin moderation enforce role checks and email verification", async () => {
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    await ctx.firestore().collection("admins").doc(ADMIN_UID).set({ role: "ADMIN" });
  });

  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const adminDb = testEnv.authenticatedContext(ADMIN_UID).firestore();
  const spoofedEmailDb = testEnv.authenticatedContext("spoof_user", {
    email: "alikazimbukhari626@gmail.com",
    email_verified: false,
  }).firestore();
  const verifiedOwnerDb = testEnv.authenticatedContext("verified_owner", {
    email: "alikazimbukhari626@gmail.com",
    email_verified: true,
  }).firestore();
  const past = new Date(Date.now() - 5000);

  // Alice creates OPEN report (VERIFIED rejected on create)
  await assertFails(
    aliceDb.collection("communityReports").doc("rep_bad").set({
      userId: ALICE_UID,
      authorName: "Alice",
      placeName: "Bridge",
      reportType: "HAZARD",
      rating: 0,
      comment: "Fake verified",
      latitude: 40.7,
      longitude: -74.0,
      status: "VERIFIED",
      createdAt: past,
      updatedAt: past,
    })
  );

  await assertSucceeds(
    aliceDb.collection("communityReports").doc("rep_1").set({
      userId: ALICE_UID,
      authorName: "Alice",
      placeName: "Golden Gate Overlook",
      reportType: "REVIEW",
      rating: 5,
      comment: "Great visibility and accessible path.",
      latitude: 37.808,
      longitude: -122.476,
      status: "OPEN",
      createdAt: past,
      updatedAt: past,
    })
  );

  // Non-admin filtered query succeeds; unfiltered query fails
  await assertSucceeds(
    aliceDb.collection("communityReports").where("status", "in", ["OPEN", "VERIFIED"]).get()
  );
  await assertFails(aliceDb.collection("communityReports").get());

  // Spoofed unverified email cannot moderate or write systemConfig
  await assertFails(
    spoofedEmailDb.collection("communityReports").doc("rep_1").update({
      status: "VERIFIED",
      updatedAt: new Date(Date.now() - 1000),
    })
  );
  await assertFails(
    spoofedEmailDb.collection("systemConfig").doc("providers").set({
      defaultProvider: "SATELLITE",
      satelliteEnabled: true,
      arNavigationEnabled: true,
      aiAssistantEnabled: true,
      maintenanceNotice: "",
      updatedBy: "spoof",
      updatedAt: past,
    })
  );

  // Admin can moderate and write systemConfig; verified owner email also has admin access
  await assertSucceeds(
    adminDb.collection("communityReports").doc("rep_1").update({
      status: "VERIFIED",
      updatedAt: new Date(Date.now() - 1000),
    })
  );
  await assertSucceeds(
    verifiedOwnerDb.collection("systemConfig").doc("providers").set({
      defaultProvider: "DARK_VECTOR",
      satelliteEnabled: true,
      arNavigationEnabled: true,
      aiAssistantEnabled: true,
      maintenanceNotice: "Operational",
      updatedBy: "verified_owner",
      updatedAt: new Date(Date.now() - 1000),
    })
  );
});
