const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ALICE_UID = "alice_uid_123";
const BOB_UID = "bob_uid_456";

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

test("Unauthenticated users cannot read or write private users, public profiles, or library items", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).get());
  await assertFails(unauthDb.collection("public_profiles").where("discoverable", "==", true).limit(25).get());
  await assertFails(
    unauthDb.collection("public_profiles").doc(ALICE_UID).set({
      userId: ALICE_UID,
      displayName: "Anon",
      displayNameLower: "anon",
      handle: "anon",
      handleLower: "anon",
      discoverable: true,
      favoriteCompetitions: [],
      createdAt: new Date(Date.now() - 1000),
      updatedAt: new Date(Date.now() - 1000),
    })
  );
});

test("Private user account isolates PII email strictly to owner", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const now = new Date(Date.now() - 1000);

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).set({
      userId: ALICE_UID,
      email: "alice@example.com",
      themeMode: "DARK",
      appLanguage: "EN",
      createdAt: now,
      updatedAt: now,
    })
  );

  await assertFails(bobDb.collection("users").doc(ALICE_UID).get());
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).update({
      themeMode: "LIGHT",
      updatedAt: new Date(Date.now() - 500),
    })
  );

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).update({
      appLanguage: "AR",
      updatedAt: new Date(Date.now() - 500),
    })
  );
});

test("Public profiles allow owner writes, bounded discoverable queries, and reject ghost/oversized fields", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const now = new Date(Date.now() - 5000);

  await assertSucceeds(
    aliceDb.collection("public_profiles").doc(ALICE_UID).set({
      userId: ALICE_UID,
      displayName: "Alice",
      displayNameLower: "alice",
      handle: "alice_dev",
      handleLower: "alice_dev",
      bio: "Movie lover",
      discoverable: true,
      favoriteCompetitions: ["PREMIER_LEAGUE", "SAUDI_PRO_LEAGUE"],
      createdAt: now,
      updatedAt: now,
    })
  );

  // Ghost field / shadow update must fail
  await assertFails(
    aliceDb.collection("public_profiles").doc(ALICE_UID).update({
      bio: "Updated bio",
      isAdmin: true,
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Cross-user update must fail
  await assertFails(
    bobDb.collection("public_profiles").doc(ALICE_UID).update({
      displayName: "Hijacked",
      displayNameLower: "hijacked",
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Filtered bounded search succeeds; unfiltered collection list fails
  await assertSucceeds(
    bobDb
      .collection("public_profiles")
      .where("discoverable", "==", true)
      .orderBy("handleLower")
      .startAt("alice")
      .endAt("alice\uf8ff")
      .limit(25)
      .get()
  );
  await assertFails(bobDb.collection("public_profiles").get());
  await assertFails(bobDb.collection("public_profiles").where("discoverable", "==", true).limit(100).get());
});

test("Public library items validate ratings, comments, immutables, and discoverable list queries", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const now = new Date(Date.now() - 5000);

  await assertSucceeds(
    aliceDb.collection("public_profiles").doc(ALICE_UID).set({
      userId: ALICE_UID,
      displayName: "Alice",
      displayNameLower: "alice",
      handle: "alice_dev",
      handleLower: "alice_dev",
      discoverable: true,
      favoriteCompetitions: [],
      createdAt: now,
      updatedAt: now,
    })
  );

  await assertSucceeds(
    aliceDb.collection("public_profiles").doc(ALICE_UID).collection("library").doc("tt0133093").set({
      ownerId: ALICE_UID,
      mediaId: "tt0133093",
      title: "The Matrix",
      posterUrl: "https://example.org/matrix.jpg",
      mediaType: "MOVIE",
      favorite: true,
      watchlist: true,
      anticipated: false,
      remindRelease: false,
      discoverable: true,
      rating: 9.5,
      comment: "Timeless sci-fi masterpiece.",
      year: "1999",
      createdAt: now,
      updatedAt: now,
    })
  );

  // Invalid rating > 10 fails
  await assertFails(
    aliceDb.collection("public_profiles").doc(ALICE_UID).collection("library").doc("tt0133093").update({
      rating: 11,
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Future timestamp tampering fails
  await assertFails(
    aliceDb.collection("public_profiles").doc(ALICE_UID).collection("library").doc("tt0133093").update({
      rating: 8.5,
      updatedAt: new Date(Date.now() + 60000),
    })
  );

  // Bob can query Alice's discoverable library bounded by limit(100), not modify it
  await assertSucceeds(
    bobDb
      .collection("public_profiles")
      .doc(ALICE_UID)
      .collection("library")
      .where("discoverable", "==", true)
      .limit(100)
      .get()
  );
  await assertFails(bobDb.collection("public_profiles").doc(ALICE_UID).collection("library").get());
  await assertFails(
    bobDb.collection("public_profiles").doc(ALICE_UID).collection("library").doc("tt0133093").update({
      comment: "Tampered",
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Owner Alice can read her own unfiltered library even if empty/non-empty
  await assertSucceeds(
    aliceDb.collection("public_profiles").doc(ALICE_UID).collection("library").get()
  );
});

test("Linked TV devices subcollection enforces owner-only access and schema validation", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const now = new Date(Date.now() - 1000);

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("linked_tvs").doc("tv_living_room_1").set({
      ownerId: ALICE_UID,
      tvId: "tv_living_room_1",
      tvName: "Living Room Android TV",
      approvedViaQr: true,
      lastApprovedAt: now,
    })
  );

  // Another user cannot read or tamper with Alice's linked TVs
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).collection("linked_tvs").doc("tv_living_room_1").get()
  );
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).collection("linked_tvs").doc("tv_living_room_1").delete()
  );

  // Oversized / ghost fields fail
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("linked_tvs").doc("tv_living_room_1").update({
      ownerId: ALICE_UID,
      tvId: "tv_living_room_1",
      tvName: "Living Room TV",
      approvedViaQr: true,
      lastApprovedAt: new Date(Date.now() - 500),
      extraSecret: "nope",
    })
  );

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("linked_tvs").limit(10).get()
  );
});
