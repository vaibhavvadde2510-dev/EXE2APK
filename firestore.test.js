const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ALICE_UID = "alice_uid_001";
const BOB_UID = "bob_uid_002";

const [emulatorHost, emulatorPortStr] = (
  process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085"
).split(":");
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

function validProject(uid, overrides = {}) {
  const now = new Date(Date.now() - 2000);
  return {
    userId: uid,
    title: "NotepadPE Analysis",
    workflow: "EXE_ANALYSIS",
    status: "ANALYZED",
    sourceFileName: "notepad_sample.exe",
    sourceFileSizeBytes: 245760,
    demoSample: false,
    sha256Hash: "e3b0c44298fc1c149afbf4c8996fb924",
    architecture: "x64 (AMD64)",
    compatibilityLevel: "High (Wine / Winlator)",
    summary: "Standard 64-bit Win32 GUI executable with no kernel drivers.",
    highlights: "PE32+ header\nGUI subsystem\nClean imports",
    aiReport: "Recommended Winlator container with Box64 and DXVK disabled.",
    createdAt: now,
    updatedAt: now,
    ...overrides,
  };
}

function validBuildJob(uid, overrides = {}) {
  const now = new Date(Date.now() - 2000);
  return {
    userId: uid,
    projectId: "proj_001",
    projectTitle: "DocsPortal Web",
    route: "GITHUB_ACTIONS",
    status: "WORKFLOW_EXPORTED",
    packageName: "com.example.docsportal",
    appName: "Docs Portal",
    artifactNote: "Push exported ZIP to GitHub and run android-apk.yml.",
    demoSample: false,
    createdAt: now,
    updatedAt: now,
    ...overrides,
  };
}

test("Unauthenticated users cannot read or write projects or buildJobs", async () => {
  const db = testEnv.unauthenticatedContext().firestore();
  await assertFails(db.collection(`users/${ALICE_UID}/projects`).get());
  await assertFails(
    db.collection(`users/${ALICE_UID}/projects`).doc("proj_1").set(validProject(ALICE_UID))
  );
  await assertFails(db.collection(`users/${ALICE_UID}/buildJobs`).get());
  await assertFails(
    db.collection(`users/${ALICE_UID}/buildJobs`).doc("job_1").set(validBuildJob(ALICE_UID))
  );
});

test("Owner can create, list, partially update, and delete MigrationProject", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const ref = aliceDb.collection(`users/${ALICE_UID}/projects`).doc("proj_001");

  await assertSucceeds(ref.set(validProject(ALICE_UID)));
  await assertSucceeds(aliceDb.collection(`users/${ALICE_UID}/projects`).get());

  await assertSucceeds(
    ref.update({
      status: "PLAN_READY",
      aiReport: "Updated Gemini migration plan.",
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Reject future timestamp
  await assertFails(
    ref.update({
      updatedAt: new Date(Date.now() + 60000),
    })
  );

  // Reject immutable createdAt mutation
  await assertFails(
    ref.update({
      createdAt: new Date(Date.now() - 100),
      updatedAt: new Date(Date.now() - 100),
    })
  );

  // Reject ghost / extra field
  await assertFails(
    aliceDb
      .collection(`users/${ALICE_UID}/projects`)
      .doc("proj_ghost")
      .set(validProject(ALICE_UID, { isVerified: true }))
  );

  // Reject @DocumentId 'id' inside payload
  await assertFails(
    aliceDb
      .collection(`users/${ALICE_UID}/projects`)
      .doc("proj_with_id")
      .set(validProject(ALICE_UID, { id: "proj_with_id" }))
  );

  // Reject invalid workflow enum
  await assertFails(
    aliceDb
      .collection(`users/${ALICE_UID}/projects`)
      .doc("proj_bad_wf")
      .set(validProject(ALICE_UID, { workflow: "MAGIC_CONVERT" }))
  );

  await assertSucceeds(ref.delete());
});

test("Cross-user access to projects and buildJobs is denied", async () => {
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const adminDb = ctx.firestore();
    await adminDb.collection(`users/${BOB_UID}/projects`).doc("bob_proj").set(validProject(BOB_UID));
    await adminDb.collection(`users/${BOB_UID}/buildJobs`).doc("bob_job").set(validBuildJob(BOB_UID));
  });

  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  await assertFails(aliceDb.collection(`users/${BOB_UID}/projects`).doc("bob_proj").get());
  await assertFails(aliceDb.collection(`users/${BOB_UID}/projects`).get());
  await assertFails(
    aliceDb.collection(`users/${BOB_UID}/projects`).doc("bob_proj").update({
      title: "Hijacked",
      updatedAt: new Date(Date.now() - 500),
    })
  );
  await assertFails(aliceDb.collection(`users/${BOB_UID}/buildJobs`).doc("bob_job").get());
  await assertFails(aliceDb.collection(`users/${BOB_UID}/buildJobs`).doc("bob_job").delete());
});

test("Owner can create, update, and list BuildJob; fake APK success status rejected", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const ref = aliceDb.collection(`users/${ALICE_UID}/buildJobs`).doc("job_001");

  await assertSucceeds(ref.set(validBuildJob(ALICE_UID)));
  await assertSucceeds(aliceDb.collection(`users/${ALICE_UID}/buildJobs`).get());

  await assertSucceeds(
    ref.update({
      status: "AWAITING_ARTIFACT",
      artifactNote: "Waiting for real GitHub Actions APK artifact.",
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Reject unapproved fake APK status
  await assertFails(
    aliceDb
      .collection(`users/${ALICE_UID}/buildJobs`)
      .doc("job_fake")
      .set(validBuildJob(ALICE_UID, { status: "APK_BUILT_FAKE" }))
  );

  // Reject spoofing userId inside owner's path
  await assertFails(
    aliceDb
      .collection(`users/${ALICE_UID}/buildJobs`)
      .doc("job_spoof")
      .set(validBuildJob(BOB_UID))
  );
});

test("UserProfile: owner can manage own profile; listing, cross-user reads, and credential fields are denied", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const now = new Date(Date.now() - 2000);

  const profileRef = aliceDb.collection("users").doc(ALICE_UID);
  await assertSucceeds(
    profileRef.set({
      userId: ALICE_UID,
      displayName: "Alice Engineer",
      organization: "Acme Mobile",
      preferredBuildRoute: "GITHUB_ACTIONS",
      bio: "Windows to Android migration lead",
      createdAt: now,
      updatedAt: now,
    })
  );

  await assertSucceeds(profileRef.get());
  await assertSucceeds(
    profileRef.update({
      displayName: "Alice Chen",
      preferredBuildRoute: "LOCAL_GRADLE",
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Reject listing all user profiles
  await assertFails(aliceDb.collection("users").get());

  // Reject cross-user read and update
  await assertFails(bobDb.collection("users").doc(ALICE_UID).get());
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).update({
      displayName: "Hijacked",
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Reject storing API key / credential fields in Firestore profile
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      geminiApiKey: "AIzaFAKE",
      updatedAt: new Date(Date.now() - 500),
    })
  );
});
