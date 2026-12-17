import { readFileSync } from 'node:fs';
import { after, before, beforeEach, describe, test } from 'node:test';
import {
  assertFails,
  assertSucceeds,
  initializeTestEnvironment,
} from '@firebase/rules-unit-testing';
import { deleteDoc, doc, getDoc, getDocs, collection, setDoc, updateDoc } from 'firebase/firestore';

const OWNER = 'journal-owner';
const STRANGER = 'journal-stranger';
const ENTRY_ID = 'entry-1';

let testEnv;

const db = (uid) => testEnv.authenticatedContext(uid).firestore();
const entryRef = (firestore, uid = OWNER, id = ENTRY_ID) => doc(firestore, 'users', uid, 'journal', id);

function entry(overrides = {}) {
  return {
    date: '2026-12-14',
    minute: 575,
    text: 'написал утром',
    placedAt: 1700000000000,
    updatedAt: 1700000000000,
    deletedAt: null,
    ...overrides,
  };
}

before(async () => {
  testEnv = await initializeTestEnvironment({
    projectId: 'tessera-rules-test',
    firestore: {
      rules: readFileSync(new URL('../firestore.rules', import.meta.url), 'utf8'),
      host: '127.0.0.1',
      port: 8080,
    },
  });
});

after(async () => {
  await testEnv.cleanup();
});

beforeEach(async () => {
  await testEnv.clearFirestore();
});

async function seed() {
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    await setDoc(entryRef(ctx.firestore()), entry());
  });
}

describe('users/{uid}/journal', () => {
  test('owner writes, reads, updates and deletes own entries', async () => {
    const ref = entryRef(db(OWNER));
    await assertSucceeds(setDoc(ref, entry()));
    await assertSucceeds(getDoc(ref));
    await assertSucceeds(updateDoc(ref, { text: 'правка', updatedAt: 1700000000001 }));
    await assertSucceeds(updateDoc(ref, { deletedAt: 1700000000002, updatedAt: 1700000000002 }));
    await assertSucceeds(deleteDoc(ref));
  });

  test('owner lists the whole journal', async () => {
    await seed();
    await assertSucceeds(getDocs(collection(db(OWNER), 'users', OWNER, 'journal')));
  });

  test('another user cannot read, list, write or delete someone else\'s entries (R71)', async () => {
    await seed();
    const ref = entryRef(db(STRANGER), OWNER);
    await assertFails(getDoc(ref));
    await assertFails(getDocs(collection(db(STRANGER), 'users', OWNER, 'journal')));
    await assertFails(setDoc(entryRef(db(STRANGER), OWNER, 'entry-2'), entry()));
    await assertFails(updateDoc(ref, { text: 'взлом', updatedAt: 1700000000009 }));
    await assertFails(deleteDoc(ref));
  });

  test('an anonymous client cannot touch the journal', async () => {
    await seed();
    const anon = testEnv.unauthenticatedContext().firestore();
    await assertFails(getDoc(entryRef(anon)));
    await assertFails(setDoc(entryRef(anon, OWNER, 'entry-2'), entry()));
  });

  test('an extra key is rejected', async () => {
    await assertFails(setDoc(entryRef(db(OWNER)), entry({ ownerId: OWNER })));
    await assertFails(setDoc(entryRef(db(OWNER)), entry({ id: ENTRY_ID })));
  });

  test('a missing required key is rejected', async () => {
    const { text, ...withoutText } = entry();
    await assertFails(setDoc(entryRef(db(OWNER)), withoutText));
    const { date, ...withoutDate } = entry();
    await assertFails(setDoc(entryRef(db(OWNER)), withoutDate));
  });

  test('a wrong type is rejected', async () => {
    const ref = entryRef(db(OWNER));
    await assertFails(setDoc(ref, entry({ minute: '575' })));
    await assertFails(setDoc(ref, entry({ minute: 575.5 })));
    await assertFails(setDoc(ref, entry({ text: 5 })));
    await assertFails(setDoc(ref, entry({ date: 20261214 })));
    await assertFails(setDoc(ref, entry({ placedAt: '1' })));
    await assertFails(setDoc(ref, entry({ updatedAt: null })));
    await assertFails(setDoc(ref, entry({ deletedAt: 'yesterday' })));
  });

  test('a malformed date or a minute outside the day is rejected', async () => {
    const ref = entryRef(db(OWNER));
    await assertFails(setDoc(ref, entry({ date: '14.12.2026' })));
    await assertFails(setDoc(ref, entry({ date: '2026-12-14T09:35' })));
    await assertFails(setDoc(ref, entry({ minute: -5 })));
    await assertFails(setDoc(ref, entry({ minute: 1440 })));
    await assertSucceeds(setDoc(ref, entry({ minute: 0 })));
    await assertSucceeds(setDoc(ref, entry({ minute: 1435 })));
  });

  test('an update that adds a foreign key is rejected', async () => {
    await seed();
    await assertFails(updateDoc(entryRef(db(OWNER)), { shared: true }));
  });

  test('deletedAt may be absent, null or an integer', async () => {
    const ref = entryRef(db(OWNER));
    const { deletedAt, ...withoutDeletedAt } = entry();
    await assertSucceeds(setDoc(ref, withoutDeletedAt));
    await assertSucceeds(setDoc(ref, entry({ deletedAt: null })));
    await assertSucceeds(setDoc(ref, entry({ deletedAt: 1700000000005 })));
  });
});
