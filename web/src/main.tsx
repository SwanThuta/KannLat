import { useEffect, useState, type FormEvent } from "react";
import { createRoot } from "react-dom/client";
import { onAuthStateChanged, signInWithEmailAndPassword, signOut, type User } from "firebase/auth";
import { collection, doc, getDoc, onSnapshot, query, serverTimestamp, where, writeBatch } from "firebase/firestore";
import { auth, db, usingEmulators } from "./firebase";
import "./style.css";

type Application = { id: string; name: string; requesterName: string; email: string };

function App() {
  const [user, setUser] = useState<User | null>(null);
  const [authorized, setAuthorized] = useState(false);
  const [loading, setLoading] = useState(true);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState("");
  const [applications, setApplications] = useState<Application[]>([]);
  const [email, setEmail] = useState("");
  const [password, setPassword] = useState("");

  useEffect(() => {
    let generation = 0;
    const unsubscribe = onAuthStateChanged(auth, async (current) => {
      const currentGeneration = ++generation;
      setUser(current);
      setAuthorized(false);
      setApplications([]);
      setLoading(true);
      try {
        if (current) {
          const admin = await getDoc(doc(db, "admins", current.uid));
          if (currentGeneration !== generation) return;
          if (admin.data()?.role === "PLATFORM_ADMIN" && admin.data()?.isActive === true) {
            setAuthorized(true);
          } else {
            setError("This account does not have active platform administrator access.");
            await signOut(auth);
          }
        }
      } catch {
        if (currentGeneration === generation) {
          setError("Could not verify administrator access. Check your connection.");
          await signOut(auth);
        }
      } finally {
        if (currentGeneration === generation) setLoading(false);
      }
    });
    return () => { generation++; unsubscribe(); };
  }, []);

  useEffect(() => {
    if (!authorized) return;
    return onSnapshot(query(collection(db, "organizationRequests"), where("status", "==", "PENDING")),
      (snapshot) => setApplications(snapshot.docs.map((item) => ({
        id: item.id, name: item.data().name, requesterName: item.data().requesterName, email: item.data().email,
      }))),
      () => setError("Could not load organization requests."));
  }, [authorized]);

  async function login(event: FormEvent) {
    event.preventDefault();
    setBusy(true);
    setError("");
    try {
      await signInWithEmailAndPassword(auth, email.trim(), password);
      setPassword("");
    } catch {
      setError("Sign-in failed. Check your credentials or connection.");
    } finally {
      setBusy(false);
    }
  }

  async function review(application: Application, approve: boolean) {
    if (!user || !authorized) return;
    if (!window.confirm(`${approve ? "Verify" : "Reject"} ${application.name}?`)) return;
    setBusy(true);
    setError("");
    try {
      const batch = writeBatch(db);
      const timestamp = serverTimestamp();
      batch.update(doc(db, "organizationRequests", application.id), {
        status: approve ? "VERIFIED" : "REJECTED", reviewedBy: user.uid, reviewedAt: timestamp,
      });
      if (approve) {
        batch.set(doc(db, "organizations", application.id), {
          name: application.name, verificationStatus: "VERIFIED", isActive: true, createdAt: timestamp,
        });
        batch.set(doc(db, "rescueMembers", application.id), {
          name: application.requesterName, email: application.email, organizationId: application.id,
          role: "ORGANIZATION_ADMIN", verificationStatus: "APPROVED", isActive: true, createdAt: timestamp,
        });
      }
      batch.set(doc(db, "auditEvents", `organization_${application.id}`), {
        actorUid: user.uid, action: approve ? "ORG_VERIFIED" : "ORG_REJECTED",
        targetId: application.id, organizationId: application.id, createdAt: timestamp,
      });
      await batch.commit();
    } catch {
      setError("Review could not be saved. The request may have changed. Refresh and try again.");
    } finally {
      setBusy(false);
    }
  }

  return (
    <main>
      <header>KANNLAT</header>
      <section>
        <p className="eyebrow">Platform administration</p>
        <h1>Admin portal</h1>
        <p className="status">Environment · {usingEmulators ? "Local emulators" : "Firebase project"}</p>
        {error && <p role="alert" className="error">{error}</p>}
        {loading ? <p>Checking access…</p> : !authorized ? (
          <form onSubmit={login}>
            <h2>Administrator sign-in</h2>
            <label>Email<input type="email" autoComplete="username" required value={email} onChange={(e) => setEmail(e.target.value)} /></label>
            <label>Password<input type="password" autoComplete="current-password" required value={password} onChange={(e) => setPassword(e.target.value)} /></label>
            <button disabled={busy}>Sign in</button>
          </form>
        ) : (
          <>
            <button className="secondary" onClick={() => { setError(""); void signOut(auth); }}>Sign out</button>
            <h2>Organization requests</h2>
            <p>Verify the organization and its representative before approving.</p>
            {applications.length === 0 && <p>No pending requests.</p>}
            {applications.map((application) => (
              <article key={application.id}>
                <h3>{application.name}</h3>
                <p>{application.requesterName} · {application.email}</p>
                <button disabled={busy} onClick={() => void review(application, true)}>Verify</button>{" "}
                <button className="secondary" disabled={busy} onClick={() => void review(application, false)}>Reject</button>
              </article>
            ))}
          </>
        )}
      </section>
    </main>
  );
}

createRoot(document.getElementById("root")!).render(<App />);
