import { useEffect, useState, type FormEvent } from "react";
import { createRoot } from "react-dom/client";
import { onAuthStateChanged, signInWithEmailAndPassword, signOut, type User } from "firebase/auth";
import { collection, doc, getDoc, onSnapshot, query, serverTimestamp, where, writeBatch } from "firebase/firestore";
import { auth, db, usingEmulators } from "./firebase";
import "./style.css";

type Application = { id: string; name: string; requesterName: string; email: string };
type ManagedOrganization = { id: string; name: string; isActive: boolean; verificationStatus: string };
type ManagedMember = {
  id: string; name: string; email: string; organizationId: string;
  role: string; verificationStatus: string; isActive: boolean;
};

function App() {
  const [user, setUser] = useState<User | null>(null);
  const [authorized, setAuthorized] = useState(false);
  const [loading, setLoading] = useState(true);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState("");
  const [applications, setApplications] = useState<Application[]>([]);
  const [organizations, setOrganizations] = useState<ManagedOrganization[]>([]);
  const [members, setMembers] = useState<ManagedMember[]>([]);
  const [email, setEmail] = useState("");
  const [password, setPassword] = useState("");

  useEffect(() => {
    let generation = 0;
    const unsubscribe = onAuthStateChanged(auth, async (current) => {
      const currentGeneration = ++generation;
      setUser(current);
      setAuthorized(false);
      setApplications([]);
      setOrganizations([]);
      setMembers([]);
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

  useEffect(() => {
    if (!authorized) return;
    const failed = () => setError("Could not load account management data.");
    const stopOrganizations = onSnapshot(collection(db, "organizations"), (snapshot) =>
      setOrganizations(snapshot.docs.map((item) => ({
        id: item.id, name: item.data().name ?? item.id, isActive: item.data().isActive === true,
        verificationStatus: item.data().verificationStatus ?? "",
      }))), failed);
    const stopMembers = onSnapshot(collection(db, "rescueMembers"), (snapshot) =>
      setMembers(snapshot.docs.map((item) => ({
        id: item.id, name: item.data().name ?? item.id, email: item.data().email ?? "",
        organizationId: item.data().organizationId ?? "", role: item.data().role ?? "",
        verificationStatus: item.data().verificationStatus ?? "", isActive: item.data().isActive === true,
      }))), failed);
    return () => { stopOrganizations(); stopMembers(); };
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

  async function setAccess(kind: "organization" | "account", id: string, organizationId: string, active: boolean, label: string) {
    if (!user || !authorized || (kind === "account" && id === user.uid)) return;
    if (!window.confirm(`${active ? "Restore" : "Suspend"} access for ${label}?`)) return;
    setBusy(true);
    setError("");
    try {
      const batch = writeBatch(db);
      const event = doc(collection(db, "auditEvents"));
      batch.update(doc(db, kind === "organization" ? "organizations" : "rescueMembers", id), {
        isActive: active, auditEventId: event.id,
      });
      const action = kind === "organization"
        ? (active ? "ORG_RESTORED" : "ORG_SUSPENDED")
        : (active ? "ACCOUNT_RESTORED" : "ACCOUNT_SUSPENDED");
      batch.set(event, {
        actorUid: user.uid, action, targetId: id, organizationId, createdAt: serverTimestamp(),
      });
      await batch.commit();
    } catch {
      setError("Access change failed. Refresh and check the current status.");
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
            <h2>Organizations</h2>
            {organizations.length === 0 && <p>No organizations.</p>}
            {organizations.map((organization) => (
              <article key={organization.id}>
                <h3>{organization.name}</h3>
                <p>{organization.verificationStatus} · {organization.isActive ? "Active" : "Suspended"}</p>
                {organization.verificationStatus === "VERIFIED" && (
                  <button className="secondary" disabled={busy} onClick={() =>
                    void setAccess("organization", organization.id, organization.id, !organization.isActive, organization.name)}>
                    {organization.isActive ? "Suspend organization" : "Restore organization"}
                  </button>
                )}
              </article>
            ))}
            <h2>Staff accounts</h2>
            {members.length === 0 && <p>No staff accounts.</p>}
            {members.map((member) => (
              <article key={member.id}>
                <h3>{member.name}</h3>
                <p>{member.email} · {member.role}</p>
                <p>{member.verificationStatus} · {member.isActive ? "Active" : "Inactive"}</p>
                {member.verificationStatus === "APPROVED" && member.id !== user?.uid && (
                  <button className="secondary" disabled={busy} onClick={() =>
                    void setAccess("account", member.id, member.organizationId, !member.isActive, member.name)}>
                    {member.isActive ? "Suspend account" : "Restore account"}
                  </button>
                )}
              </article>
            ))}
          </>
        )}
      </section>
    </main>
  );
}

createRoot(document.getElementById("root")!).render(<App />);
