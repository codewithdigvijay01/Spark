import { test, describe, before, after, beforeEach } from 'node:test';
import { createRequire } from 'node:module';
import { readFileSync } from 'node:fs';

const require = createRequire(import.meta.url);
const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds
} = require('@firebase/rules-unit-testing');

let testEnv;
const rulesContent = readFileSync('firestore.rules', 'utf8');

before(async () => {
  testEnv = await initializeTestEnvironment({
    projectId: 'demo-no-project',
    firestore: {
      rules: rulesContent,
    },
  });
});

after(async () => {
  if (testEnv) {
    await testEnv.cleanup();
  }
  // Restore firestore.rules on the emulator after testEnv.cleanup() so Tier 2 Robolectric tests see the active rules
  await fetch(
    `http://${process.env.FIRESTORE_EMULATOR_HOST || '127.0.0.1:8085'}/emulator/v1/projects/demo-no-project:securityRules`,
    {
      method: 'PUT',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({
        rules: {
          files: [{ name: 'firestore.rules', content: rulesContent }],
        },
      }),
    }
  ).catch(() => {});
});

beforeEach(async () => {
  await testEnv.clearFirestore();
});

describe('Users collection security rules', () => {
  test('authenticated owner can create and read their own user profile', async () => {
    const aliceContext = testEnv.authenticatedContext('alice');
    const aliceDb = aliceContext.firestore();
    const userRef = aliceDb.collection('users').doc('alice');
    const now = new Date();

    await assertSucceeds(
      userRef.set({
        userId: 'alice',
        email: 'alice@example.com',
        displayName: 'Alice',
        photoUrl: 'https://example.com/alice.png',
        createdAt: now,
        updatedAt: now,
      })
    );

    await assertSucceeds(userRef.get());
  });

  test('authenticated user cannot read or write another user profile', async () => {
    const now = new Date();
    await testEnv.withSecurityRulesDisabled(async (context) => {
      const adminDb = context.firestore();
      await adminDb.collection('users').doc('alice').set({
        userId: 'alice',
        email: 'alice@example.com',
        displayName: 'Alice',
        createdAt: now,
        updatedAt: now,
      });
    });

    const bobContext = testEnv.authenticatedContext('bob');
    const bobDb = bobContext.firestore();
    const aliceRef = bobDb.collection('users').doc('alice');

    await assertFails(aliceRef.get());
    await assertFails(
      aliceRef.set({
        userId: 'alice',
        email: 'bob@example.com',
        displayName: 'Hacked',
        createdAt: now,
        updatedAt: now,
      })
    );
  });

  test('unauthenticated user cannot read or write any user profile', async () => {
    const unauthContext = testEnv.unauthenticatedContext();
    const unauthDb = unauthContext.firestore();
    const userRef = unauthDb.collection('users').doc('alice');
    const now = new Date();

    await assertFails(userRef.get());
    await assertFails(
      userRef.set({
        userId: 'alice',
        email: 'alice@example.com',
        displayName: 'Alice',
        createdAt: now,
        updatedAt: now,
      })
    );
  });

  test('authenticated owner can store coarse ageGroup/ageSource/ageVerifiedAt and cannot store DOB', async () => {
    const aliceContext = testEnv.authenticatedContext('alice');
    const aliceDb = aliceContext.firestore();
    const userRef = aliceDb.collection('users').doc('alice');
    const now = new Date();

    await assertSucceeds(
      userRef.set({
        userId: 'alice',
        email: 'alice@example.com',
        displayName: 'Alice',
        ageGroup: 'teen_13_17',
        ageSource: 'google',
        ageVerifiedAt: 1731840000000,
        createdAt: now,
        updatedAt: now,
      })
    );

    await assertSucceeds(
      userRef.update({
        ageGroup: 'adult_18_plus',
        ageSource: 'self',
        ageVerifiedAt: 1731840005000,
        updatedAt: now,
      })
    );

    // Reject storing exact date of birth fields
    await assertFails(
      userRef.update({
        dob: '2009-05-14',
        updatedAt: now,
      })
    );

    // Reject unknown ageGroup enum
    await assertFails(
      userRef.update({
        ageGroup: '16',
        ageSource: 'google',
        updatedAt: now,
      })
    );
  });
});

describe('Chat sessions & messages subcollection security rules', () => {
  test('authenticated owner can create, list, update, and delete their own chat session and messages', async () => {
    const aliceContext = testEnv.authenticatedContext('alice');
    const aliceDb = aliceContext.firestore();
    const sessionRef = aliceDb.collection('users').doc('alice').collection('sessions').doc('session-1');
    const now = new Date();

    await assertSucceeds(
      sessionRef.set({
        userId: 'alice',
        title: 'Explain Quantum Computing',
        lastMessagePreview: 'Quantum computing uses qubits...',
        messageCount: 2,
        selectedToolId: 'deep_research',
        selectedToolLabel: 'Deep Research',
        source: 'chat',
        usedWeb: true,
        category: 'science',
        createdAt: now,
        updatedAt: now,
      })
    );

    await assertSucceeds(sessionRef.get());
    await assertSucceeds(aliceDb.collection('users').doc('alice').collection('sessions').get());

    const msgRef = sessionRef.collection('messages').doc('msg-1');
    await assertSucceeds(
      msgRef.set({
        userId: 'alice',
        sessionId: 'session-1',
        role: 'user',
        text: 'Explain Quantum Computing simply',
        usedWebSearch: false,
        createdAt: now,
      })
    );

    await assertSucceeds(msgRef.get());
    await assertSucceeds(sessionRef.collection('messages').get());
    await assertSucceeds(msgRef.delete());
    await assertSucceeds(sessionRef.delete());
  });

  test('authenticated user cannot access another user chat sessions or messages', async () => {
    const now = new Date();
    await testEnv.withSecurityRulesDisabled(async (context) => {
      const adminDb = context.firestore();
      await adminDb.collection('users').doc('alice').collection('sessions').doc('session-1').set({
        userId: 'alice',
        title: 'Private Chat',
        lastMessagePreview: 'Top secret',
        messageCount: 1,
        createdAt: now,
        updatedAt: now,
      });
    });

    const bobContext = testEnv.authenticatedContext('bob');
    const bobDb = bobContext.firestore();

    await assertFails(bobDb.collection('users').doc('alice').collection('sessions').doc('session-1').get());
    await assertFails(bobDb.collection('users').doc('alice').collection('sessions').get());
    await assertFails(
      bobDb.collection('users').doc('alice').collection('sessions').doc('session-2').set({
        userId: 'alice',
        title: 'Injected Chat',
        lastMessagePreview: 'Spoofed',
        messageCount: 1,
        createdAt: now,
        updatedAt: now,
      })
    );
  });

  test('rejects invalid chat session schema or mismatched userId', async () => {
    const aliceContext = testEnv.authenticatedContext('alice');
    const aliceDb = aliceContext.firestore();
    const now = new Date();

    // Empty title is rejected
    await assertFails(
      aliceDb.collection('users').doc('alice').collection('sessions').doc('bad-session').set({
        userId: 'alice',
        title: '',
        lastMessagePreview: 'Preview',
        messageCount: 1,
        createdAt: now,
        updatedAt: now,
      })
    );

    // Invalid role in message is rejected
    await assertFails(
      aliceDb.collection('users').doc('alice').collection('sessions').doc('session-1').collection('messages').doc('bad-msg').set({
        userId: 'alice',
        sessionId: 'session-1',
        role: 'system_hacker',
        text: 'Hello',
        usedWebSearch: false,
        createdAt: now,
      })
    );
  });

  test('authenticated owner can create, read, update, and delete custom personas and memories', async () => {
    const aliceContext = testEnv.authenticatedContext('alice');
    const aliceDb = aliceContext.firestore();
    const bobContext = testEnv.authenticatedContext('bob');
    const bobDb = bobContext.firestore();

    const personaRef = aliceDb.collection('users').doc('alice').collection('personas').doc('persona-1');
    await assertSucceeds(
      personaRef.set({
        id: 'persona-1',
        userId: 'alice',
        name: 'Rust Mentor',
        iconName: 'code',
        instruction: 'Explain ownership and lifetimes concisely with code first.',
        toneChips: ['Code first', 'Short'],
        languagePreference: 'English',
        createdAt: 1700000000000,
        updatedAt: 1700000000000,
      })
    );
    await assertSucceeds(personaRef.get());
    await assertFails(bobDb.collection('users').doc('alice').collection('personas').doc('persona-1').get());

    const memoryRef = aliceDb.collection('users').doc('alice').collection('memories').doc('mem-1');
    await assertSucceeds(
      memoryRef.set({
        id: 'mem-1',
        userId: 'alice',
        content: 'Prefers concise Kotlin and Jetpack Compose examples',
        category: 'Preference',
        createdAt: 1700000000000,
        sourceChatId: 'session-1',
        sourceChatTitle: 'Android Architecture',
        isActive: true,
      })
    );
    await assertSucceeds(memoryRef.get());
    await assertFails(bobDb.collection('users').doc('alice').collection('memories').doc('mem-1').get());
    await assertSucceeds(memoryRef.delete());
    await assertSucceeds(personaRef.delete());
  });

  test('authenticated owner can create, read, update, and delete study decks, notes, and custom tools', async () => {
    const aliceContext = testEnv.authenticatedContext('alice');
    const aliceDb = aliceContext.firestore();
    const bobContext = testEnv.authenticatedContext('bob');
    const bobDb = bobContext.firestore();

    const deckRef = aliceDb.collection('users').doc('alice').collection('decks').doc('deck-1');
    await assertSucceeds(
      deckRef.set({
        id: 'deck-1',
        userId: 'alice',
        title: 'Quantum Mechanics Flashcards',
        deckType: 'flashcards',
        difficulty: 'Medium',
        language: 'English',
        itemsJson: '[{"id":"1","front":"Q1","back":"A1","box":1,"nextReviewAt":0}]',
        createdAt: 1700000000000,
        updatedAt: 1700000000000,
        lastStudiedAt: 1700000000000,
      })
    );
    await assertSucceeds(deckRef.get());
    await assertFails(bobDb.collection('users').doc('alice').collection('decks').doc('deck-1').get());

    const noteRef = aliceDb.collection('users').doc('alice').collection('notes').doc('note-1');
    await assertSucceeds(
      noteRef.set({
        id: 'note-1',
        userId: 'alice',
        title: 'Thermodynamics Revision Notes',
        subject: 'Physics',
        markdownContent: '# First Law\n- Energy is conserved',
        structuredJson: '{}',
        createdAt: 1700000000000,
        updatedAt: 1700000000000,
      })
    );
    await assertSucceeds(noteRef.get());
    await assertFails(bobDb.collection('users').doc('alice').collection('notes').doc('note-1').get());

    const toolRef = aliceDb.collection('users').doc('alice').collection('tools').doc('tool-1');
    await assertSucceeds(
      toolRef.set({
        id: 'tool-1',
        userId: 'alice',
        name: 'SQL Optimizer',
        iconName: 'code',
        colorHex: '#2563EB',
        description: 'Optimizes slow SQL queries',
        instruction: 'Analyze the SQL query and return an optimized query with index suggestions.',
        fieldsJson: '[]',
        outputFormat: 'markdown',
        sampleInput: 'SELECT * FROM users',
        isImported: false,
        isTrusted: true,
        allowMemoryAccess: false,
        createdAt: 1700000000000,
        updatedAt: 1700000000000,
      })
    );
    await assertSucceeds(toolRef.get());
    await assertFails(bobDb.collection('users').doc('alice').collection('tools').doc('tool-1').get());

    await assertSucceeds(deckRef.delete());
    await assertSucceeds(noteRef.delete());
    await assertSucceeds(toolRef.delete());
  });

  test('authenticated owner can manage scheduledTasks, integrations, executionHistory, and taskPermissions with strict cross-user isolation', async () => {
    const aliceContext = testEnv.authenticatedContext('alice');
    const aliceDb = aliceContext.firestore();
    const bobContext = testEnv.authenticatedContext('bob');
    const bobDb = bobContext.firestore();
    const unauthDb = testEnv.unauthenticatedContext().firestore();

    const taskRef = aliceDb.collection('users').doc('alice').collection('scheduledTasks').doc('task-1');
    const validTask = {
      taskId: 'task-1',
      ownerId: 'alice',
      title: 'YouTube Upload Reminder',
      description: 'Remind me tomorrow at 10 AM to upload my YouTube video.',
      actionPlan: '{"steps":[{"id":"s1","toolId":"device_notification","title":"Send notification"}]}',
      scheduleType: 'ONE_TIME',
      scheduledAt: 1762884000000,
      timezone: 'America/Los_Angeles',
      recurrence: 'NONE',
      executionStatus: 'SCHEDULED',
      requiredIntegrations: ['youtube_data_api'],
      approvalStatus: 'APPROVED',
      notificationPreferences: '{"notifyOnComplete":true,"notifyOnFailure":true}',
      createdAt: 1762797600000,
      updatedAt: 1762797600000,
      lastExecutedAt: 0,
      nextExecutionAt: 1762884000000,
      idempotencyKey: 'idem_task_1_1762884000000',
      retryCount: 0,
    };

    await assertSucceeds(taskRef.set(validTask));
    await assertSucceeds(taskRef.get());
    await assertSucceeds(aliceDb.collection('users').doc('alice').collection('scheduledTasks').get());

    // Cross-user & unauthenticated access denied
    await assertFails(bobDb.collection('users').doc('alice').collection('scheduledTasks').doc('task-1').get());
    await assertFails(unauthDb.collection('users').doc('alice').collection('scheduledTasks').doc('task-1').get());

    // Shadow field rejected
    await assertFails(
      aliceDb.collection('users').doc('alice').collection('scheduledTasks').doc('task-bad').set({
        ...validTask,
        taskId: 'task-bad',
        unexpectedField: true,
      })
    );

    // Integrations subcollection
    const intRef = aliceDb.collection('users').doc('alice').collection('integrations').doc('google_calendar');
    await assertSucceeds(
      intRef.set({
        integrationId: 'google_calendar',
        ownerId: 'alice',
        serviceName: 'Google Calendar',
        category: 'GOOGLE',
        connectionStatus: 'CONNECTED',
        grantedScopes: ['https://www.googleapis.com/auth/calendar.events'],
        accountLabel: 'alice@example.com',
        credentialReferenceId: 'vault_ref_sha256_calendar',
        connectedAt: 1762797600000,
        expiresAt: 1762884000000,
        updatedAt: 1762797600000,
      })
    );
    await assertSucceeds(intRef.get());
    await assertFails(bobDb.collection('users').doc('alice').collection('integrations').doc('google_calendar').get());

    // Execution history subcollection
    const execRef = aliceDb.collection('users').doc('alice').collection('executionHistory').doc('exec-1');
    await assertSucceeds(
      execRef.set({
        executionId: 'exec-1',
        taskId: 'task-1',
        ownerId: 'alice',
        taskTitle: 'YouTube Upload Reminder',
        status: 'COMPLETED',
        idempotencyKey: 'idem_task_1_1762884000000',
        timelineJson: '[{"timestamp":1762884000000,"label":"Scheduled"},{"timestamp":1762884001000,"label":"Notification sent"}]',
        resultSummary: 'Reminder notification delivered.',
        startedAt: 1762884000000,
        completedAt: 1762884001000,
      })
    );
    await assertSucceeds(execRef.get());
    await assertFails(bobDb.collection('users').doc('alice').collection('executionHistory').doc('exec-1').get());

    // Task permissions subcollection
    const permRef = aliceDb.collection('users').doc('alice').collection('taskPermissions').doc('post_notifications');
    await assertSucceeds(
      permRef.set({
        permissionId: 'post_notifications',
        ownerId: 'alice',
        permissionType: 'POST_NOTIFICATIONS',
        status: 'GRANTED',
        updatedAt: 1762797600000,
      })
    );
    await assertSucceeds(permRef.get());
    await assertFails(bobDb.collection('users').doc('alice').collection('taskPermissions').doc('post_notifications').get());

    // Installed plugins subcollection
    const pluginRef = aliceDb.collection('users').doc('alice').collection('installedPlugins').doc('spark_study_architect');
    await assertSucceeds(
      pluginRef.set({
        pluginId: 'spark_study_architect',
        ownerId: 'alice',
        name: 'Academic Study & Flashcard Architect',
        installedVersion: '1.2.0',
        manifestVersion: '2.0',
        installationStatus: 'INSTALLED',
        isEnabled: true,
        registeredToolIds: ['plugin_create_study_deck', 'plugin_save_cornell_note'],
        grantedPermissions: ['local_storage_study_decks'],
        packageSignatureHash: 'sha256:9f86d081884c7d659a2feaa0c55ad015a3bf4f1b2b0b822cd15d6c15b0f00a08',
        installedAt: 1762797600000,
        updatedAt: 1762797600000,
      })
    );
    await assertSucceeds(pluginRef.get());
    await assertFails(bobDb.collection('users').doc('alice').collection('installedPlugins').doc('spark_study_architect').get());

    // Plugin execution logs subcollection
    const logRef = aliceDb.collection('users').doc('alice').collection('pluginExecutionLogs').doc('log-1');
    await assertSucceeds(
      logRef.set({
        logId: 'log-1',
        ownerId: 'alice',
        pluginId: 'spark_study_architect',
        pluginName: 'Academic Study & Flashcard Architect',
        toolId: 'plugin_create_study_deck',
        toolName: 'Create Study Deck',
        inputSummary: '{"topic":"Cellular Respiration"}',
        outputSummary: 'Created deck with 5 flashcards.',
        status: 'COMPLETED',
        wasConfirmedByUser: true,
        executedAt: 1762797605000,
      })
    );
    await assertSucceeds(logRef.get());
    await assertFails(bobDb.collection('users').doc('alice').collection('pluginExecutionLogs').doc('log-1').get());
  });
});

describe('Personality settings subcollection security rules', () => {
  test('authenticated owner can create, update, and read users/{uid}/settings/personality', async () => {
    const aliceContext = testEnv.authenticatedContext('alice');
    const aliceDb = aliceContext.firestore();
    const prefRef = aliceDb.collection('users').doc('alice').collection('settings').doc('personality');
    const now = new Date();

    await assertSucceeds(
      prefRef.set({
        userId: 'alice',
        styleTone: 'Friendly',
        warmth: 2,
        enthusiasm: 1,
        headersAndLists: 2,
        emoji: 0,
        customInstructions: 'Explain step by step with practical examples.',
        updatedAt: now,
      })
    );

    await assertSucceeds(prefRef.get());
    await assertSucceeds(
      prefRef.update({
        styleTone: 'Candid',
        emoji: 2,
        updatedAt: now,
      })
    );
  });

  test('authenticated user cannot read or write another user personality settings', async () => {
    const now = new Date();
    await testEnv.withSecurityRulesDisabled(async (context) => {
      const adminDb = context.firestore();
      await adminDb.collection('users').doc('alice').collection('settings').doc('personality').set({
        userId: 'alice',
        styleTone: 'Default',
        warmth: 1,
        enthusiasm: 1,
        headersAndLists: 1,
        emoji: 1,
        customInstructions: 'Private custom instruction.',
        updatedAt: now,
      });
    });

    const bobContext = testEnv.authenticatedContext('bob');
    const bobDb = bobContext.firestore();
    const alicePrefRef = bobDb.collection('users').doc('alice').collection('settings').doc('personality');

    await assertFails(alicePrefRef.get());
    await assertFails(
      alicePrefRef.set({
        userId: 'alice',
        styleTone: 'Efficient',
        warmth: 0,
        enthusiasm: 0,
        headersAndLists: 0,
        emoji: 0,
        customInstructions: 'Tampered',
        updatedAt: now,
      })
    );
  });

  test('unauthenticated user cannot read or write personality settings', async () => {
    const unauthDb = testEnv.unauthenticatedContext().firestore();
    const prefRef = unauthDb.collection('users').doc('alice').collection('settings').doc('personality');
    const now = new Date();

    await assertFails(prefRef.get());
    await assertFails(
      prefRef.set({
        userId: 'alice',
        styleTone: 'Default',
        warmth: 1,
        enthusiasm: 1,
        headersAndLists: 1,
        emoji: 1,
        customInstructions: '',
        updatedAt: now,
      })
    );
  });

  test('rejects invalid settingId, enum styleTone, out-of-range slider, or >1500 char customInstructions', async () => {
    const aliceContext = testEnv.authenticatedContext('alice');
    const aliceDb = aliceContext.firestore();
    const now = new Date();

    await assertFails(
      aliceDb.collection('users').doc('alice').collection('settings').doc('other').set({
        userId: 'alice',
        styleTone: 'Default',
        warmth: 1,
        enthusiasm: 1,
        headersAndLists: 1,
        emoji: 1,
        customInstructions: '',
        updatedAt: now,
      })
    );

    await assertFails(
      aliceDb.collection('users').doc('alice').collection('settings').doc('personality').set({
        userId: 'alice',
        styleTone: 'Pirate',
        warmth: 1,
        enthusiasm: 1,
        headersAndLists: 1,
        emoji: 1,
        customInstructions: '',
        updatedAt: now,
      })
    );

    await assertFails(
      aliceDb.collection('users').doc('alice').collection('settings').doc('personality').set({
        userId: 'alice',
        styleTone: 'Default',
        warmth: 3,
        enthusiasm: 1,
        headersAndLists: 1,
        emoji: 1,
        customInstructions: '',
        updatedAt: now,
      })
    );

    await assertFails(
      aliceDb.collection('users').doc('alice').collection('settings').doc('personality').set({
        userId: 'alice',
        styleTone: 'Default',
        warmth: 1,
        enthusiasm: 1,
        headersAndLists: 1,
        emoji: 1,
        customInstructions: 'a'.repeat(1501),
        updatedAt: now,
      })
    );
  });
});

describe('Step 10: Parental Controls & Smart Family Management security rules', () => {
  test('authenticated user can create email or hashed-phone familyInvite, and raw phone numbers are rejected', async () => {
    const parentCtx = testEnv.authenticatedContext('parent_1', { email: 'parent@example.com' });
    const parentDb = parentCtx.firestore();
    const createdAt = 1763380000000;
    const expiresAt = createdAt + 7 * 24 * 60 * 60 * 1000;

    // Valid email invite
    await assertSucceeds(
      parentDb.collection('familyInvites').doc('inv_email_1').set({
        inviteId: 'inv_email_1',
        fromUid: 'parent_1',
        fromName: 'Priya Sharma',
        fromEmail: 'parent@example.com',
        inviteMethod: 'email',
        toEmail: 'child@example.com',
        relation: 'child',
        status: 'pending',
        code: 'SPK94A2B',
        createdAt,
        expiresAt,
        updatedAt: createdAt,
      })
    );

    // Valid hashed phone invite (64-char SHA-256 hex)
    await assertSucceeds(
      parentDb.collection('familyInvites').doc('inv_phone_1').set({
        inviteId: 'inv_phone_1',
        fromUid: 'parent_1',
        fromName: 'Priya Sharma',
        inviteMethod: 'phone',
        phoneHash: 'a'.repeat(64),
        relation: 'child',
        status: 'pending',
        code: 'SPK77C8D',
        createdAt,
        expiresAt,
        updatedAt: createdAt,
      })
    );

    // Reject raw phone number field
    await assertFails(
      parentDb.collection('familyInvites').doc('inv_bad_phone').set({
        inviteId: 'inv_bad_phone',
        fromUid: 'parent_1',
        fromName: 'Priya Sharma',
        inviteMethod: 'phone',
        phoneNumber: '+14155552671',
        phoneHash: 'a'.repeat(64),
        relation: 'child',
        status: 'pending',
        code: 'SPK11E2F',
        createdAt,
        expiresAt,
        updatedAt: createdAt,
      })
    );

    // Reject self-invite by email
    await assertFails(
      parentDb.collection('familyInvites').doc('inv_self').set({
        inviteId: 'inv_self',
        fromUid: 'parent_1',
        fromName: 'Priya Sharma',
        inviteMethod: 'email',
        toEmail: 'parent@example.com',
        relation: 'child',
        status: 'pending',
        code: 'SPK00SELF',
        createdAt,
        expiresAt,
        updatedAt: createdAt,
      })
    );
  });

  test('recipient can accept invite, create family link, and only linked active parent can write parentalControls while child cannot modify restrictions', async () => {
    const parentCtx = testEnv.authenticatedContext('parent_1', { email: 'parent@example.com' });
    const parentDb = parentCtx.firestore();
    const childCtx = testEnv.authenticatedContext('child_1', { email: 'child@example.com' });
    const childDb = childCtx.firestore();
    const strangerCtx = testEnv.authenticatedContext('stranger_1', { email: 'stranger@example.com' });
    const strangerDb = strangerCtx.firestore();

    const createdAt = 1763380000000;
    const expiresAt = createdAt + 7 * 24 * 60 * 60 * 1000;

    // 1. Child sends invite to parent ("My parent or guardian" -> relation = 'parent')
    const inviteRefParent = childDb.collection('familyInvites').doc('inv_1');
    await assertSucceeds(
      inviteRefParent.set({
        inviteId: 'inv_1',
        fromUid: 'child_1',
        fromName: 'Aarav Sharma',
        fromEmail: 'child@example.com',
        inviteMethod: 'email',
        toEmail: 'parent@example.com',
        relation: 'parent',
        status: 'pending',
        code: 'FAM12345',
        createdAt,
        expiresAt,
        updatedAt: createdAt,
      })
    );

    // 2. Parent accepts invite and creates active family link
    await assertSucceeds(
      parentDb.collection('familyInvites').doc('inv_1').update({
        status: 'accepted',
        acceptedByUid: 'parent_1',
        acceptedByName: 'Priya Sharma',
        updatedAt: createdAt + 5000,
      })
    );

    const linkRef = parentDb.collection('families').doc('parent_1_child_1');
    await assertSucceeds(
      linkRef.set({
        linkId: 'parent_1_child_1',
        parentUid: 'parent_1',
        parentName: 'Priya Sharma',
        parentEmail: 'parent@example.com',
        childUid: 'child_1',
        childName: 'Aarav Sharma',
        childEmail: 'child@example.com',
        status: 'active',
        inviteId: 'inv_1',
        createdAt: createdAt + 5000,
        updatedAt: createdAt + 5000,
      })
    );

    // Both parent and child can read the family link, stranger cannot
    await assertSucceeds(parentDb.collection('families').doc('parent_1_child_1').get());
    await assertSucceeds(childDb.collection('families').doc('parent_1_child_1').get());
    await assertFails(strangerDb.collection('families').doc('parent_1_child_1').get());

    // 3. Linked active parent can create and update parentalControls/{child_1}
    const controlsPayload = {
      childUid: 'child_1',
      parentUid: 'parent_1',
      parentName: 'Priya Sharma',
      dailyLimitEnabled: true,
      dailyLimitMinutes: 90,
      quietHoursEnabled: true,
      quietStartMinuteOfDay: 1260,
      quietEndMinuteOfDay: 420,
      quietDaysMask: 127,
      timezoneId: 'Asia/Kolkata',
      imageGenAllowed: false,
      webSearchAllowed: false,
      pluginsAllowed: false,
      phoneControlAllowed: false,
      voiceAllowed: true,
      contentSafetyMode: 'strict',
      updatedAt: createdAt + 10000,
    };

    await assertSucceeds(
      parentDb.collection('parentalControls').doc('child_1').set(controlsPayload)
    );

    // Child can READ parentalControls/{child_1}, and parent can READ it
    await assertSucceeds(childDb.collection('parentalControls').doc('child_1').get());
    await assertSucceeds(parentDb.collection('parentalControls').doc('child_1').get());
    await assertFails(strangerDb.collection('parentalControls').doc('child_1').get());

    // 4. Child CANNOT modify or delete parentalControls/{child_1}
    await assertFails(
      childDb.collection('parentalControls').doc('child_1').update({
        dailyLimitEnabled: false,
        webSearchAllowed: true,
        updatedAt: createdAt + 20000,
      })
    );
    await assertFails(childDb.collection('parentalControls').doc('child_1').delete());

    // 5. Child can write privacy-preserving familyUsage/{child_1} (minutes only, no chat content)
    await assertSucceeds(
      childDb.collection('familyUsage').doc('child_1').set({
        childUid: 'child_1',
        parentUid: 'parent_1',
        dayEpoch: 20774,
        dateLabel: '2026-11-17',
        usedMinutesToday: 35,
        weeklyMinutesJson: '{"2026-11-17":35}',
        updatedAt: createdAt + 30000,
      })
    );
    await assertSucceeds(parentDb.collection('familyUsage').doc('child_1').get());
    await assertFails(strangerDb.collection('familyUsage').doc('child_1').get());

    // 6. Unlinking stops parent from updating parentalControls/{child_1}
    await assertSucceeds(
      childDb.collection('families').doc('parent_1_child_1').update({
        status: 'unlinked',
        unlinkedByUid: 'child_1',
        updatedAt: createdAt + 40000,
      })
    );

    await assertFails(
      parentDb.collection('parentalControls').doc('child_1').update({
        dailyLimitMinutes: 30,
        updatedAt: createdAt + 50000,
      })
    );
  });
});

describe('Step 11: Notification settings subcollection security rules', () => {
  test('authenticated owner can create, update, and read users/{uid}/settings/notifications', async () => {
    const aliceDb = testEnv.authenticatedContext('alice').firestore();
    const bobDb = testEnv.authenticatedContext('bob').firestore();
    const unauthDb = testEnv.unauthenticatedContext().firestore();
    const notifRef = aliceDb.collection('users').doc('alice').collection('settings').doc('notifications');
    const now = new Date(Date.now() - 1000);

    const validPayload = {
      userId: 'alice',
      muteAll: false,
      quietHoursEnabled: true,
      quietStartMinute: 1320,
      quietEndMinute: 420,
      dailyTipMinute: 540,
      schedules: 'push_and_in_app',
      sparkAgent: 'push_and_in_app',
      responses: 'push_and_in_app',
      tasks: 'in_app_only',
      personalizedTips: 'push_and_in_app',
      usage: 'in_app_only',
      projects: 'off',
      updatedAt: now,
    };

    await assertSucceeds(notifRef.set(validPayload));
    await assertSucceeds(notifRef.get());

    // Partial update of category mode and muteAll succeeds
    await assertSucceeds(
      notifRef.update({
        muteAll: true,
        responses: 'in_app_only',
        updatedAt: new Date(Date.now() - 500),
      })
    );

    // Cross-user and unauthenticated reads/writes are denied
    await assertFails(bobDb.collection('users').doc('alice').collection('settings').doc('notifications').get());
    await assertFails(
      bobDb.collection('users').doc('alice').collection('settings').doc('notifications').set(validPayload)
    );
    await assertFails(unauthDb.collection('users').doc('alice').collection('settings').doc('notifications').get());
  });

  test('rejects invalid delivery mode, out-of-range minutes, or extra unknown fields in notifications settings', async () => {
    const aliceDb = testEnv.authenticatedContext('alice').firestore();
    const notifRef = aliceDb.collection('users').doc('alice').collection('settings').doc('notifications');
    const now = new Date(Date.now() - 1000);

    const base = {
      userId: 'alice',
      muteAll: false,
      quietHoursEnabled: false,
      quietStartMinute: 1320,
      quietEndMinute: 420,
      dailyTipMinute: 540,
      schedules: 'push_and_in_app',
      sparkAgent: 'push_and_in_app',
      responses: 'push_and_in_app',
      tasks: 'push_and_in_app',
      personalizedTips: 'push_and_in_app',
      usage: 'push_and_in_app',
      projects: 'push_and_in_app',
      updatedAt: now,
    };

    // Invalid delivery enum
    await assertFails(notifRef.set({ ...base, schedules: 'email_only' }));
    // Out-of-range minute (> 1439)
    await assertFails(notifRef.set({ ...base, quietStartMinute: 1500 }));
    // Unexpected extra field (e.g. marketing)
    await assertFails(notifRef.set({ ...base, marketing: 'push_and_in_app' }));
  });
});






describe('Signed-in metadata mirrors and paged session cleanup', () => {
  function owner(name = 'alex', provider = 'google.com') {
    return testEnv.authenticatedContext(name, { firebase: { sign_in_provider: provider } })
      .firestore().doc('users/alex');
  }

  test('only the nonanonymous owner can read and update validated automation metadata', async () => {
    const path = 'automations/auto_abcd';
    const data = { id:'auto_abcd', name:'Daily note', description:'Summarize notes',
      triggerType:'MANUAL', triggerSummary:'Manual', triggerHour:9, triggerMinute:0,
      conditionSummary:'', aiProcessingPrompt:'Summarize notes', actionType:'AI_SUMMARY_NOTIFICATION',
      requiredPluginIds:[], isActive:true, lastRunAtMillis:0, lastRunStatus:'', updatedAt:10 };
    const doc = owner().firestore.doc('users/alex/' + path);
    await assertSucceeds(doc.set(data));
    await assertSucceeds(doc.update({isActive:false}));
    await assertFails(doc.update({triggerHour:24}));
    await assertFails(doc.update({accessToken:'forbidden'}));
    await assertFails(owner('other').firestore.doc('users/alex/' + path).get());
    await assertFails(owner('other').firestore.doc('users/alex/' + path).set(data));
    await assertFails(owner('alex','anonymous').firestore.doc('users/alex/' + path).get());
    await assertSucceeds(doc.delete());
  });

  test('approval mirrors cannot modify the server approval namespace or change action identity', async () => {
    const data = {id:'apr_example', sourceKind:'Chat Plugin', sourceId:'project', sourceTitle:'Notes',
      actionType:'SEND_EMAIL', proposedActionTitle:'Review', connectedService:'Mail', targetSummary:'Message',
      expectedOutcome:'Review draft',status:'PENDING',createdAtMillis:30,decidedAtMillis:0,resultSummary:''};
    const approvals = owner().collection('action_approvals');
    const doc = approvals.doc(data.id);
    await assertSucceeds(doc.set(data));
    await assertSucceeds(doc.update({status:'REJECTED', decidedAtMillis:65}));
    await assertFails(doc.update({actionType:'DELETE_CONNECTED_DATA'}));
    await assertFails(doc.update({payloadJson:'unexpected'}));
    await assertFails(owner('other').collection('action_approvals').doc(data.id).get());
    await assertFails(owner('other').collection('action_approvals').doc(data.id).delete());
    const serverId = 'sched_approval_example';
    await assertFails(approvals.doc(serverId).set({...data,id:serverId}));
    await assertFails(approvals.doc(serverId).delete());
    await assertSucceeds(doc.delete());
  });

  test('paged deletion of 501 message documents leaves no child behind and cannot affect another owner', async () => {
    const chat = owner().collection('sessions').doc('a');
    await testEnv.withSecurityRulesDisabled(async context => {
      const db = context.firestore();
      await db.doc(chat.path).set({userId:'alex'});
      for (const [start,end] of [[0,300],[300,501]]) {
        const batch = db.batch();
        for (let index=start; index<end; index++) batch.set(db.doc(chat.path + '/messages/m' + index), {text:'demo'});
        await batch.commit();
      }
    });
    await assertFails(owner('other').collection('sessions').doc('a').collection('messages').doc('m0').delete());
    let count=0;
    for (;;) {
      const next = await assertSucceeds(chat.collection('messages').limit(250).get());
      if (next.empty) break;
      const batch = chat.firestore.batch();
      next.docs.forEach(doc => batch.delete(doc.ref));
      await assertSucceeds(batch.commit());
      count += next.size;
    }
    if (count !== 501) throw new Error('Incomplete removal');
    await assertSucceeds(chat.delete());
    if (!(await chat.collection('messages').get()).empty) throw new Error('Orphaned messages');
  });
});

describe('Spark owner policy and personal navigation', () => {
  const config = {schema:1,revision:3,available:['chat','projects','hub','settings','code','plugins','schedule','images'],
    defaults:['chat','hub'],audiences:{projects:['makers'],plugins:['staff']}};
  function db(uid){ return testEnv.authenticatedContext(uid).firestore() }
  const membership={schema:1,cohort:'makers',denied:['images']}
  test('one to five personal pins, no duplicate, injection, stale timestamp or cross-user edit', async()=>{
    const pins = db('alice').doc('users/alice/preferences/navigation');
    const stamp = require('firebase/firestore').serverTimestamp;
    for(const tabs of [['chat'],['settings'],['hub','projects','schedule','research','chat']])
      await assertSucceeds(pins.set({schema:1,tabs,updatedAt:stamp()}));
    for(const tabs of [[],['chat','chat'],['unknown'],['chat','projects','hub','code','settings','schedule']])
      await assertFails(pins.set({schema:1,tabs,updatedAt:stamp()}));
    await assertFails(pins.set({schema:1,tabs:['chat'],updatedAt:stamp(),cohort:'makers'}));
    await assertFails(pins.set({schema:1,tabs:['chat'],updatedAt:new Date(1)}));
    await assertFails(db('bob').doc(pins.path).get());
    await assertFails(db('bob').doc(pins.path).delete());
    await assertSucceeds(pins.delete());
  });
  test('owner-only policy, read own membership, no member enumeration',async()=>{
    const alice=db('alice');
    await assertFails(alice.doc('spark_config/navigation').set(config));
    await assertFails(alice.doc('spark_access/alice').set(membership));
    await assertFails(alice.collection('spark_access').get());
    await assertFails(alice.doc('spark_access/bob').get());
    await assertSucceeds(alice.doc('spark_access/alice').get());
    await assertSucceeds(alice.doc('spark_config/navigation').get());
    await assertFails(testEnv.unauthenticatedContext().firestore().doc('spark_config/navigation').get());
  });
  test('cohort, per-user denial, feature removal and malformed config are enforced on direct database access', async()=>{
    const alice=db('alice');
    const projects=alice.collection('users/alice/projects');
    await assertSucceeds(projects.get());
    async function admin(path, data) {
      await testEnv.withSecurityRulesDisabled(async ctx=>ctx.firestore().doc(path).set(data));
    }
    await admin('spark_config/navigation',config);
    await assertFails(projects.get());
    await admin('spark_access/alice',membership);
    await assertSucceeds(projects.get());
    await assertFails(alice.collection('users/alice/installedPlugins').get());
    await assertFails(alice.doc('users/alice/spark_images/id').set({href:'test'}));
    await assertSucceeds(alice.collection('users/alice/scheduledTasks').get());
    await admin('spark_config/navigation',{...config,available:config.available.filter(s=>s!=='projects')});
    await assertFails(projects.get());
    await admin('spark_config/navigation',{...config,schema:2});
    await assertFails(projects.get());
    await assertSucceeds(alice.collection('users/alice/sessions').get());
  });
});
