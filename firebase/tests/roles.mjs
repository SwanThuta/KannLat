import assert from "node:assert/strict";
import { randomUUID } from "node:crypto";

// These fixed loopback endpoints never target the cloud project.
const auth = "http://127.0.0.1:9099/identitytoolkit.googleapis.com/v1";
const docs = "http://127.0.0.1:8080/v1/projects/demo-kannlat/databases/(default)/documents";
const password = "emulator-test-password";
const run = randomUUID();

async function signUp(email) {
  const response = await fetch(`${auth}/accounts:signUp?key=demo-key`, {
    method: "POST", headers: { "Content-Type": "application/json" },
    body: JSON.stringify({ ...(email ? { email, password } : {}), returnSecureToken: true }),
  });
  assert.equal(response.status, 200, "emulator sign-up");
  const { localId: uid, idToken: token } = await response.json();
  assert.ok(uid && token);
  return { uid, token };
}
function fields(data) {
  return Object.fromEntries(Object.entries(data).map(([key, value]) => [
    key, typeof value === "boolean" ? { booleanValue: value } : { stringValue: value },
  ]));
}
async function write(path, data, token) {
  return fetch(`${docs}/${path}`, {
    method: "PATCH",
    headers: { "Content-Type": "application/json", Authorization: `Bearer ${token}` },
    body: JSON.stringify({ fields: fields(data) }),
  });
}
async function read(path, token) {
  return fetch(`${docs}/${path}`, { headers: { Authorization: `Bearer ${token}` } });
}
async function seed(path, data) {
  // The emulator's owner token bypasses rules for test fixtures only.
  assert.equal((await write(path, data, "owner")).status, 200, `seed ${path}`);
}
async function requestMembership(user, data) {
  return fetch(`${docs}:commit`, {
    method: "POST",
    headers: { "Content-Type": "application/json", Authorization: `Bearer ${user.token}` },
    body: JSON.stringify({ writes: [{
      update: {
        name: `projects/demo-kannlat/databases/(default)/documents/rescueMembers/${user.uid}`,
        fields: fields(data),
      },
      updateTransforms: [{ fieldPath: "createdAt", setToServerValue: "REQUEST_TIME" }],
      currentDocument: { exists: false },
    }] }),
  });
}

const anonymous = await signUp();
const admin = await signUp(`admin-${run}@example.com`);
const orgAdmin = await signUp(`org-admin-${run}@example.com`);
const member = await signUp(`member-${run}@example.com`);
const other = await signUp(`other-${run}@example.com`);
const pending = await signUp(`pending-${run}@example.com`);
await seed("organizations/org-a", { name: "A", verificationStatus: "VERIFIED", isActive: true });
await seed("organizations/org-b", { name: "B", verificationStatus: "VERIFIED", isActive: true });
await seed(`admins/${admin.uid}`, { role: "PLATFORM_ADMIN", isActive: true });
await seed(`rescueMembers/${orgAdmin.uid}`, {
  organizationId: "org-a", role: "ORGANIZATION_ADMIN", verificationStatus: "APPROVED", isActive: true,
});
for (const [user, organizationId] of [[member, "org-a"], [other, "org-b"]]) {
  await seed(`rescueMembers/${user.uid}`, {
    organizationId, role: "RESCUE_MEMBER", verificationStatus: "APPROVED", isActive: true,
  });
}
await seed(`rescueMembers/${pending.uid}`, {
  organizationId: "org-a", role: "ORGANIZATION_ADMIN", verificationStatus: "PENDING", isActive: true,
});
assert.equal((await read(`rescueMembers/${member.uid}`, member.token)).status, 200);
assert.equal((await read(`rescueMembers/${pending.uid}`, pending.token)).status, 200);
assert.equal((await read(`rescueMembers/${member.uid}`, pending.token)).status, 403);
assert.equal((await read(`rescueMembers/${member.uid}`, orgAdmin.token)).status, 200);
assert.equal((await read(`rescueMembers/${other.uid}`, orgAdmin.token)).status, 403);
assert.equal((await read(`rescueMembers/${other.uid}`, member.token)).status, 403);
assert.equal((await read(`rescueMembers/${other.uid}`, admin.token)).status, 200);
assert.equal((await read("organizations/org-a", anonymous.token)).status, 403);
assert.equal((await write(`rescueMembers/${member.uid}`, {
  organizationId: "org-a", role: "ORGANIZATION_ADMIN", verificationStatus: "APPROVED", isActive: true,
}, member.token)).status, 403);
assert.equal((await write(`admins/${member.uid}`, { role: "PLATFORM_ADMIN", isActive: true }, member.token)).status, 403);
assert.equal((await write("organizations/org-a", { isActive: false }, orgAdmin.token)).status, 403);
await seed("organizations/org-a", { name: "A", verificationStatus: "VERIFIED", isActive: false });
assert.equal((await read(`rescueMembers/${member.uid}`, orgAdmin.token)).status, 403);
await seed(`admins/${admin.uid}`, { role: "PLATFORM_ADMIN", isActive: false });
assert.equal((await read(`rescueMembers/${other.uid}`, admin.token)).status, 403);

const applicantEmail = `applicant-${run}@example.com`;
const applicant = await signUp(applicantEmail);
const application = {
  name: "Applicant", email: applicantEmail, organizationId: "org-b",
  role: "RESCUE_MEMBER", verificationStatus: "PENDING", isActive: false,
};
assert.equal((await requestMembership(applicant, { ...application, role: "ORGANIZATION_ADMIN" })).status, 403);
assert.equal((await requestMembership(applicant, { ...application, verificationStatus: "APPROVED" })).status, 403);
assert.equal((await requestMembership(applicant, { ...application, isActive: true })).status, 403);
assert.equal((await requestMembership(applicant, { ...application, email: "other@example.com" })).status, 403);
assert.equal((await requestMembership(applicant, { ...application, organizationId: "org-a" })).status, 403);
assert.equal((await requestMembership(applicant, { ...application, extra: "unexpected" })).status, 403);
assert.equal((await requestMembership(applicant, application)).status, 200);
assert.equal((await requestMembership(applicant, application)).status, 409);
assert.equal((await write(`rescueMembers/${applicant.uid}`, { role: "ORGANIZATION_ADMIN" }, applicant.token)).status, 403);
console.log("Role reads, organization isolation, suspension and privilege-escalation denials passed.");
