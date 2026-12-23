import { initializeApp } from "firebase/app";
import { connectAuthEmulator, getAuth } from "firebase/auth";
import { connectFirestoreEmulator, getFirestore } from "firebase/firestore";

export const usingEmulators = import.meta.env.MODE !== "release" &&
  import.meta.env.VITE_USE_EMULATORS !== "false";

const config = usingEmulators
  ? {
      apiKey: "demo-key",
      authDomain: "demo-kannlat.firebaseapp.com",
      projectId: "demo-kannlat",
      appId: "1:123456789:web:demo",
    }
  : {
      apiKey: import.meta.env.VITE_FIREBASE_API_KEY,
      authDomain: import.meta.env.VITE_FIREBASE_AUTH_DOMAIN,
      projectId: import.meta.env.VITE_FIREBASE_PROJECT_ID,
      appId: import.meta.env.VITE_FIREBASE_APP_ID,
    };

if (Object.values(config).some((value) => !value)) {
  throw new Error("Missing Firebase configuration. See web/README.md.");
}

export const firebaseApp = initializeApp(config);
export const auth = getAuth(firebaseApp);
export const db = getFirestore(firebaseApp);

if (usingEmulators) {
  connectAuthEmulator(auth, "http://127.0.0.1:9099", { disableWarnings: true });
  connectFirestoreEmulator(db, "127.0.0.1", 8080);
}
