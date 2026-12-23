const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ALICE_UID = "alice_qusai_123";
const BOB_UID = "bob_qusai_456";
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
  if (testEnv) await testEnv.cleanup();
});

beforeEach(async () => {
  if (testEnv) await testEnv.clearFirestore();
});

test("Unauthenticated users are denied all access", async () => {
  const unauth = testEnv.unauthenticatedContext().firestore();
  await assertFails(unauth.collection("users").doc(ALICE_UID).get());
  await assertFails(unauth.collection("users").doc(ALICE_UID).collection("sessions").get());
  await assertFails(unauth.collection("users").doc(ALICE_UID).collection("study_notes").get());
  await assertFails(unauth.collection("users").doc(ALICE_UID).collection("creations").get());
});

test("Owner can create/update profile, sessions, messages, notes, and creations matching Kotlin payloads", async () => {
  const alice = testEnv.authenticatedContext(ALICE_UID).firestore();
  const past = new Date(Date.now() - 5000);
  const recent = new Date(Date.now() - 1000);

  // Profile
  await assertSucceeds(
    alice.collection("users").doc(ALICE_UID).set({
      userId: ALICE_UID,
      displayName: "Qusai Student",
      createdAt: past,
      updatedAt: past,
    })
  );
  await assertSucceeds(
    alice.collection("users").doc(ALICE_UID).update({
      displayName: "Qusai Researcher",
      updatedAt: recent,
    })
  );

  // Session + Message
  await assertSucceeds(
    alice.collection("users").doc(ALICE_UID).collection("sessions").doc("sess_1").set({
      userId: ALICE_UID,
      title: "شرح الفيزياء النووية",
      mode: "RESEARCH",
      createdAt: past,
      updatedAt: past,
    })
  );
  await assertSucceeds(
    alice.collection("users").doc(ALICE_UID).collection("sessions").get()
  );
  await assertSucceeds(
    alice.collection("users").doc(ALICE_UID).collection("sessions").doc("sess_1").collection("messages").doc("msg_1").set({
      userId: ALICE_UID,
      sessionId: "sess_1",
      role: "user",
      text: "اشرح لي الانشطار النووي ببساطة",
      mode: "RESEARCH",
      createdAt: past,
    })
  );
  await assertSucceeds(
    alice.collection("users").doc(ALICE_UID).collection("sessions").doc("sess_1").collection("messages").get()
  );

  // Study Note
  await assertSucceeds(
    alice.collection("users").doc(ALICE_UID).collection("study_notes").doc("note_1").set({
      userId: ALICE_UID,
      toolType: "SUMMARIZE",
      title: "ملخص تاريخ الأندلس",
      inputPrompt: "لخص أهم مراحل الأندلس",
      outputText: "نقاط رئيسية للمراجعة...",
      createdAt: past,
      updatedAt: past,
    })
  );
  await assertSucceeds(
    alice.collection("users").doc(ALICE_UID).collection("study_notes").get()
  );

  // Creation metadata (no @DocumentId `id` field, optional localThumbnailPath omitted)
  await assertSucceeds(
    alice.collection("users").doc(ALICE_UID).collection("creations").doc("cr_1").set({
      userId: ALICE_UID,
      mediaType: "VIDEO",
      title: "رحلة إلى المريخ",
      prompt: "فيديو تعليمي عن المريخ",
      style: "سينمائي فاخر",
      aspectRatio: "9:16",
      localFilePath: "/data/user/0/app/files/creations/vid_1.mp4",
      durationMs: 9600,
      hasVoiceover: true,
      createdAt: past,
    })
  );
  await assertSucceeds(
    alice.collection("users").doc(ALICE_UID).collection("creations").get()
  );
});

test("Cross-user reads/writes and invalid/ghost payloads are rejected", async () => {
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    await ctx.firestore().collection("users").doc(BOB_UID).collection("study_notes").doc("bob_note").set({
      userId: BOB_UID,
      toolType: "TRANSLATE",
      title: "Bob private note",
      inputPrompt: "Hello",
      outputText: "مرحبا",
      createdAt: new Date(Date.now() - 5000),
      updatedAt: new Date(Date.now() - 5000),
    });
  });

  const alice = testEnv.authenticatedContext(ALICE_UID).firestore();
  const past = new Date(Date.now() - 5000);
  const future = new Date(Date.now() + 60000);

  // Cross-user denied
  await assertFails(alice.collection("users").doc(BOB_UID).collection("study_notes").doc("bob_note").get());
  await assertFails(alice.collection("users").doc(BOB_UID).collection("study_notes").get());

  // Extra ghost field & @DocumentId `id` rejected
  await assertFails(
    alice.collection("users").doc(ALICE_UID).collection("study_notes").doc("ghost_1").set({
      id: "ghost_1",
      userId: ALICE_UID,
      toolType: "CODE",
      title: "Ghost",
      inputPrompt: "code",
      outputText: "out",
      createdAt: past,
      updatedAt: past,
    })
  );
  await assertFails(
    alice.collection("users").doc(ALICE_UID).collection("sessions").doc("s_bad").set({
      userId: ALICE_UID,
      title: "Future timestamp",
      mode: "CHAT",
      createdAt: future,
      updatedAt: future,
    })
  );
  await assertFails(
    alice.collection("users").doc(ALICE_UID).collection("creations").doc("c_bad").set({
      userId: ALICE_UID,
      mediaType: "IMAGE",
      title: "Bad ratio",
      prompt: "test",
      style: "cinematic",
      aspectRatio: "21:9",
      localFilePath: "/tmp/x.jpg",
      durationMs: 0,
      hasVoiceover: false,
      createdAt: past,
    })
  );
});
