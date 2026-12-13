import { getApp, getApps, initializeApp } from 'firebase/app';
import {
  GoogleAuthProvider,
  browserLocalPersistence,
  browserSessionPersistence,
  getAuth,
  getRedirectResult,
  inMemoryPersistence,
  setPersistence,
  signInWithPopup,
  signInWithRedirect,
  signOut,
  type UserCredential,
} from 'firebase/auth';
import { doc, getDocFromServer, getFirestore } from 'firebase/firestore';
import firebaseConfig from '../../../firebase-applet-config.json';
import {
  signInWithGoogleYouTube,
  signOutGoogleYouTube,
} from '../../services/googleYouTubeAuth';

const app = getApps().length > 0 ? getApp() : initializeApp(firebaseConfig);
const firestoreDatabaseId = (firebaseConfig as { firestoreDatabaseId?: string }).firestoreDatabaseId;
export const db = firestoreDatabaseId ? getFirestore(app, firestoreDatabaseId) : getFirestore(app);
export const auth = getAuth(app);

export const googleProvider = new GoogleAuthProvider();
googleProvider.addScope('https://www.googleapis.com/auth/youtube.readonly');
googleProvider.addScope('profile');
googleProvider.addScope('email');
googleProvider.setCustomParameters({ prompt: 'select_account' });

let persistenceReadyPromise: Promise<void> | null = null;

function ensureAuthPersistence(): Promise<void> {
  if (!persistenceReadyPromise) {
    persistenceReadyPromise = setPersistence(auth, browserLocalPersistence)
      .catch(() => setPersistence(auth, browserSessionPersistence))
      .catch(() => setPersistence(auth, inMemoryPersistence))
      .catch(() => undefined);
  }
  return persistenceReadyPromise;
}

void ensureAuthPersistence();

export enum OperationType {
  CREATE = 'create',
  UPDATE = 'update',
  DELETE = 'delete',
  LIST = 'list',
  GET = 'get',
  WRITE = 'write',
}

export interface FirestoreErrorInfo {
  error: string;
  operationType: OperationType;
  path: string | null;
  authInfo: {
    userId?: string | null;
    email?: string | null;
    emailVerified?: boolean | null;
    isAnonymous?: boolean | null;
    tenantId?: string | null;
    providerInfo?: {
      providerId?: string | null;
      email?: string | null;
    }[];
  };
}

export function handleFirestoreError(
  error: unknown,
  operationType: OperationType,
  path: string | null
): never {
  const errInfo: FirestoreErrorInfo = {
    error: error instanceof Error ? error.message : String(error),
    authInfo: {
      userId: auth.currentUser?.uid,
      email: auth.currentUser?.email,
      emailVerified: auth.currentUser?.emailVerified,
      isAnonymous: auth.currentUser?.isAnonymous,
      tenantId: auth.currentUser?.tenantId,
      providerInfo:
        auth.currentUser?.providerData?.map((provider) => ({
          providerId: provider.providerId,
          email: provider.email,
        })) || [],
    },
    operationType,
    path,
  };
  console.error('Firestore Error: ', JSON.stringify(errInfo));
  throw new Error(JSON.stringify(errInfo));
}

export async function testConnection() {
  try {
    await getDocFromServer(doc(db, 'test', 'connection'));
  } catch {
    // Guest Mode works offline/without Firestore probe
  }
}

export interface RealGoogleSignInOutcome {
  uid: string;
  name: string;
  email: string;
  photoURL?: string;
  accessToken: string | null;
  source: 'firebase' | 'google-oauth';
  redirecting?: boolean;
}

export function extractGoogleAccessToken(cred: UserCredential | null): string | null {
  if (!cred) return null;
  const oauth = GoogleAuthProvider.credentialFromResult(cred);
  return oauth?.accessToken ?? null;
}

export async function checkGoogleRedirectSignIn(): Promise<RealGoogleSignInOutcome | null> {
  try {
    await ensureAuthPersistence();
    const res = await getRedirectResult(auth);
    if (!res?.user) return null;
    return {
      uid: res.user.uid,
      name: res.user.displayName || 'Google User',
      email: res.user.email || '',
      photoURL: res.user.photoURL || undefined,
      accessToken: extractGoogleAccessToken(res),
      source: 'firebase',
    };
  } catch {
    return null;
  }
}

/**
 * 100% Real Google Account + YouTube Sign-In:
 * 1. Tries Firebase Auth Google OAuth popup (with youtube.readonly scope)
 * 2. If browser blocks popup -> initiates real Google OAuth redirect flow
 * 3. If host domain isn't listed in Firebase Authorized Domains -> falls back to real Google Identity Services OAuth
 * Zero fake or simulated login.
 */
export async function signInWithGoogleAccount(): Promise<RealGoogleSignInOutcome> {
  await ensureAuthPersistence();
  try {
    const cred = await signInWithPopup(auth, googleProvider);
    return {
      uid: cred.user.uid,
      name: cred.user.displayName || 'Google User',
      email: cred.user.email || '',
      photoURL: cred.user.photoURL || undefined,
      accessToken: extractGoogleAccessToken(cred),
      source: 'firebase',
    };
  } catch (err) {
    const code =
      typeof err === 'object' && err !== null && 'code' in err
        ? String((err as { code?: unknown }).code || '')
        : '';

    if (code === 'auth/popup-blocked') {
      await signInWithRedirect(auth, googleProvider);
      return {
        uid: '',
        name: '',
        email: '',
        accessToken: null,
        source: 'firebase',
        redirecting: true,
      };
    }

    if (code === 'auth/unauthorized-domain' || code === 'auth/operation-not-supported-in-this-environment') {
      // Fall back to real Google Identity Services OAuth (official Google Sign-In)
      const gisRes = await signInWithGoogleYouTube();
      return {
        uid: gisRes.profile.uid,
        name: gisRes.profile.displayName,
        email: gisRes.profile.email,
        photoURL: gisRes.profile.photoURL || undefined,
        accessToken: gisRes.accessToken,
        source: 'google-oauth',
      };
    }

    throw err;
  }
}

export async function signOutGoogleAccount() {
  await Promise.allSettled([signOut(auth), signOutGoogleYouTube()]);
}

export function formatGoogleAuthError(err: unknown): string {
  const code =
    typeof err === 'object' && err !== null && 'code' in err
      ? String((err as { code?: unknown }).code || '')
      : '';
  const msg = err instanceof Error ? err.message : String(err || '');

  if (code === 'auth/popup-blocked' || msg.includes('popup-blocked')) {
    return 'Browser blocked the Google Sign-In popup. Redirecting to Google Sign-In or allow popups for this site.';
  }
  if (
    code === 'auth/popup-closed-by-user' ||
    code === 'auth/cancelled-popup-request' ||
    msg.includes('popup-closed-by-user')
  ) {
    return 'Google Sign-In window closed before finishing. Tap Sign in with Google again to continue.';
  }
  if (code === 'auth/unauthorized-domain' || msg.includes('unauthorized-domain')) {
    const host = typeof window !== 'undefined' ? window.location.hostname : 'this domain';
    return `Domain "${host}" needs authorization in Firebase Console -> Authentication -> Authorized domains, or open from the published app URL.`;
  }
  if (code === 'auth/operation-not-allowed') {
    return 'Google Sign-In provider is not enabled yet in Firebase Console -> Authentication -> Sign-in method.';
  }
  if (code === 'auth/network-request-failed') {
    return 'Network error while connecting to Google Sign-In. Check your internet connection and retry.';
  }
  if (code) {
    return `Google Sign-In could not finish (${code}). Please retry in a standard browser tab.`;
  }
  return msg || 'Could not complete Google Sign-In right now. Please allow popups and try again.';
}
