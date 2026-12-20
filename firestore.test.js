const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const PARENT_UID = "parent_uid_1";
const CHILD_UID = "child_uid_2";
const STRANGER_UID = "stranger_uid_3";
const PAIRING_CODE = "482910375612";

const [emulatorHost, emulatorPortStr] = (
  process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085"
).split(":");
const emulatorPort = parseInt(emulatorPortStr, 10);

function sampleProfile(uid, ts) {
  return {
    userId: uid,
    username: "ayah_budi",
    displayName: "Budi Santoso",
    passwordHash: "AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=",
    passwordSalt: "BBBBBBBBBBBBBBBBBBBBBB==",
    role: "PARENT",
    activeChildCode: "",
    createdAt: ts,
    updatedAt: ts,
  };
}

function sampleDevice(childUid, ts) {
  return {
    childUid,
    parentUid: "",
    paired: false,
    childName: "HP Adik",
    dailyLimitMinutes: 120,
    usedMinutesToday: 0,
    screenLocked: false,
    latitude: 0.0,
    longitude: 0.0,
    locationAccuracy: 0.0,
    lightLux: 120.0,
    flashEnabled: false,
    flashAutoMode: true,
    cameraFacing: "BACK",
    cameraActive: false,
    audioRecording: false,
    audioDurationSec: 0,
    lastAudioLevelDb: -40.0,
    pendingTtsMessage: "",
    pendingTtsNonce: 0,
    pendingCameraSnapshot: false,
    pendingSnapshotNonce: 0,
    snapshotBase64: "",
    snapshotFacing: "BACK",
    snapshotFlashUsed: false,
    snapshotLux: 0.0,
    createdAt: ts,
    updatedAt: ts,
  };
}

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

test("Unauthenticated users cannot read or write users, logs, or devices", async () => {
  const db = testEnv.unauthenticatedContext().firestore();
  const ts = new Date(Date.now() - 1000);
  await assertFails(db.collection("users").doc(PARENT_UID).get());
  await assertFails(db.collection("users").doc(PARENT_UID).set(sampleProfile(PARENT_UID, ts)));
  await assertFails(db.collection("devices").doc(PAIRING_CODE).get());
  await assertFails(db.collection("devices").doc(PAIRING_CODE).set(sampleDevice(CHILD_UID, ts)));
});

test("Owner can create, read, update user profile and logs; cross-user denied", async () => {
  const parentDb = testEnv.authenticatedContext(PARENT_UID).firestore();
  const strangerDb = testEnv.authenticatedContext(STRANGER_UID).firestore();
  const ts = new Date(Date.now() - 5000);

  await assertSucceeds(parentDb.collection("users").doc(PARENT_UID).set(sampleProfile(PARENT_UID, ts)));
  await assertSucceeds(parentDb.collection("users").doc(PARENT_UID).get());
  await assertFails(strangerDb.collection("users").doc(PARENT_UID).get());

  // Partial update preserving createdAt
  await assertSucceeds(
    parentDb.collection("users").doc(PARENT_UID).update({
      activeChildCode: PAIRING_CODE,
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Reject ghost field & future timestamp
  await assertFails(
    parentDb.collection("users").doc(PARENT_UID).update({
      isAdmin: true,
      updatedAt: new Date(Date.now() - 1000),
    })
  );
  await assertFails(
    parentDb.collection("users").doc(PARENT_UID).update({
      displayName: "Future",
      updatedAt: new Date(Date.now() + 60000),
    })
  );

  // Logs subcollection
  await assertSucceeds(
    parentDb.collection("users").doc(PARENT_UID).collection("logs").doc("log_1").set({
      userId: PARENT_UID,
      deviceCode: PAIRING_CODE,
      eventType: "PAIRING",
      title: "Perangkat Terhubung",
      detail: "Pairing 12 digit berhasil.",
      createdAt: ts,
      updatedAt: ts,
    })
  );
  await assertSucceeds(
    parentDb.collection("users").doc(PARENT_UID).collection("logs").get()
  );
  await assertFails(
    strangerDb.collection("users").doc(PARENT_UID).collection("logs").get()
  );
});

test("12-digit pairing flow: child creates, parent claims, stranger locked out after pair", async () => {
  const childDb = testEnv.authenticatedContext(CHILD_UID).firestore();
  const parentDb = testEnv.authenticatedContext(PARENT_UID).firestore();
  const strangerDb = testEnv.authenticatedContext(STRANGER_UID).firestore();
  const ts = new Date(Date.now() - 5000);

  // Reject non-12-digit pairing code
  await assertFails(childDb.collection("devices").doc("12345").set(sampleDevice(CHILD_UID, ts)));

  // Reject @DocumentId "id" field in payload
  await assertFails(
    childDb.collection("devices").doc(PAIRING_CODE).set({
      id: PAIRING_CODE,
      ...sampleDevice(CHILD_UID, ts),
    })
  );

  // Child creates unpaired 12-digit device slot
  await assertSucceeds(
    childDb.collection("devices").doc(PAIRING_CODE).set(sampleDevice(CHILD_UID, ts))
  );

  // Parent claims the unpaired code
  await assertSucceeds(
    parentDb.collection("devices").doc(PAIRING_CODE).update({
      parentUid: PARENT_UID,
      paired: true,
      childName: "HP Rani",
      updatedAt: new Date(Date.now() - 2000),
    })
  );

  // Stranger cannot read or tamper with a paired device
  await assertFails(strangerDb.collection("devices").doc(PAIRING_CODE).get());
  await assertFails(
    strangerDb.collection("devices").doc(PAIRING_CODE).update({
      screenLocked: true,
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Scoped list queries succeed; unfiltered list fails
  await assertSucceeds(
    parentDb.collection("devices").where("parentUid", "==", PARENT_UID).get()
  );
  await assertSucceeds(
    childDb.collection("devices").where("childUid", "==", CHILD_UID).get()
  );
  await assertFails(strangerDb.collection("devices").get());

  // Parent sends control commands (TTS, camera lens, screen limit, lock)
  await assertSucceeds(
    parentDb.collection("devices").doc(PAIRING_CODE).update({
      dailyLimitMinutes: 90,
      screenLocked: true,
      cameraFacing: "FRONT",
      flashAutoMode: true,
      pendingTtsMessage: "Waktunya istirahat mata",
      pendingTtsNonce: 1,
      pendingCameraSnapshot: true,
      pendingSnapshotNonce: 1,
      audioRecording: true,
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Child updates telemetry & acks
  await assertSucceeds(
    childDb.collection("devices").doc(PAIRING_CODE).update({
      usedMinutesToday: 42,
      latitude: -6.2088,
      longitude: 106.8456,
      locationAccuracy: 12.5,
      locationUpdatedAt: new Date(Date.now() - 500),
      lightLux: 8.2,
      flashEnabled: true,
      audioDurationSec: 15,
      lastAudioLevelDb: 48.0,
      pendingTtsMessage: "",
      pendingCameraSnapshot: false,
      snapshotBase64: "AAAA",
      snapshotFacing: "FRONT",
      snapshotFlashUsed: true,
      snapshotLux: 8.2,
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Child CANNOT overwrite dailyLimitMinutes or parentUid
  await assertFails(
    childDb.collection("devices").doc(PAIRING_CODE).update({
      dailyLimitMinutes: 600,
      updatedAt: new Date(Date.now() - 200),
    })
  );

  // Parent unpairs cleanly
  await assertSucceeds(
    parentDb.collection("devices").doc(PAIRING_CODE).update({
      paired: false,
      parentUid: "",
      updatedAt: new Date(Date.now() - 100),
    })
  );
});

test("Same Google account can test both Child and Parent modes on one 12-digit code", async () => {
  const sameDb = testEnv.authenticatedContext(PARENT_UID).firestore();
  const ts = new Date(Date.now() - 5000);

  await assertSucceeds(
    sameDb.collection("devices").doc(PAIRING_CODE).set(sampleDevice(PARENT_UID, ts))
  );
  await assertSucceeds(
    sameDb.collection("devices").doc(PAIRING_CODE).update({
      parentUid: PARENT_UID,
      paired: true,
      childName: "Mode Uji",
      updatedAt: new Date(Date.now() - 2000),
    })
  );
  await assertSucceeds(
    sameDb.collection("devices").doc(PAIRING_CODE).update({
      dailyLimitMinutes: 60,
      updatedAt: new Date(Date.now() - 1000),
    })
  );
  await assertSucceeds(
    sameDb.collection("devices").doc(PAIRING_CODE).update({
      lightLux: 5.0,
      flashEnabled: true,
      updatedAt: new Date(Date.now() - 500),
    })
  );
});
