// Run only through the local demo emulators.
const authUrl = "http://127.0.0.1:9099/identitytoolkit.googleapis.com/v1/accounts:signUp?key=demo-key";
const documentUrl = "http://127.0.0.1:8080/v1/projects/demo-kannlat/databases/(default)/documents/sosRequests/smoke";

const signIn = await fetch(authUrl, {
  method: "POST",
  headers: { "Content-Type": "application/json" },
  body: JSON.stringify({ returnSecureToken: true }),
});
if (!signIn.ok) throw new Error(`Anonymous emulator sign-in failed: ${signIn.status}`);
const { idToken } = await signIn.json();
if (!idToken) throw new Error("Anonymous emulator sign-in returned no token.");

const write = await fetch(documentUrl, {
  method: "PATCH",
  headers: { "Content-Type": "application/json", Authorization: `Bearer ${idToken}` },
  body: JSON.stringify({ fields: { status: { stringValue: "PENDING" } } }),
});
if (write.status !== 403) throw new Error(`Expected denied write, received ${write.status}.`);
console.log("Anonymous emulator sign-in and default-deny Firestore rules verified.");
