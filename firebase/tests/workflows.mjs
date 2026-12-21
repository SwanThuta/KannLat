import assert from "node:assert/strict";
import { randomUUID } from "node:crypto";

const root = "projects/demo-kannlat/databases/(default)/documents";
const api = `http://127.0.0.1:8080/v1/${root}`;
const auth = "http://127.0.0.1:9099/identitytoolkit.googleapis.com/v1/accounts:signUp?key=demo-key";
const run = randomUUID();
async function account(label) {
  const email = `${label}-${run}@example.com`;
  const response = await fetch(auth, {
    method: "POST", headers: { "Content-Type": "application/json" },
    body: JSON.stringify({ email, password: "emulator-password", returnSecureToken: true }),
  });
  assert.equal(response.status, 200);
  const { localId: uid, idToken: token } = await response.json();
  return { uid, token, email };
}
function fields(data) {
  return Object.fromEntries(Object.entries(data).map(([k, v]) =>
    [k, typeof v === "boolean" ? { booleanValue: v } : { stringValue: v }]));
}
function put(path, data, timestamp, update = false) {
  return {
    update: { name: `${root}/${path}`, fields: fields(data) },
    ...(update ? { updateMask: { fieldPaths: Object.keys(data) } } : { currentDocument: { exists: false } }),
    ...(timestamp ? { updateTransforms: [{ fieldPath: timestamp, setToServerValue: "REQUEST_TIME" }] } : {}),
  };
}
async function commit(token, writes) {
  return fetch(`${api}:commit`, {
    method: "POST", headers: { "Content-Type": "application/json", Authorization: `Bearer ${token}` },
    body: JSON.stringify({ writes }),
  });
}
async function seed(path, data) {
  assert.equal((await commit("owner", [put(path, data)])).status, 200, `seed ${path}`);
}
const admin = await account("admin");
const requester = await account("requester");
const member = await account("member");
const outsider = await account("outsider");
const rejected = await account("rejected");
const otherAdmin = await account("other-admin");
await seed(`admins/${admin.uid}`, { role: "PLATFORM_ADMIN", isActive: true });
const request = put(`organizationRequests/${requester.uid}`, {
  name: "Rescue A", requesterName: "Representative", email: requester.email, status: "PENDING",
}, "createdAt");
assert.equal((await commit(requester.token, [request])).status, 200);
const review = put(`organizationRequests/${requester.uid}`, {
  status: "VERIFIED", reviewedBy: admin.uid,
}, "reviewedAt", true);
const organization = put(`organizations/${requester.uid}`, {
  name: "Rescue A", verificationStatus: "VERIFIED", isActive: true,
}, "createdAt");
const firstAdmin = put(`rescueMembers/${requester.uid}`, {
  name: "Representative", email: requester.email, organizationId: requester.uid,
  role: "ORGANIZATION_ADMIN", verificationStatus: "APPROVED", isActive: true,
}, "createdAt");
const orgAudit = put(`auditEvents/organization_${requester.uid}`, {
  actorUid: admin.uid, action: "ORG_VERIFIED", targetId: requester.uid, organizationId: requester.uid,
}, "createdAt");
assert.equal((await commit(requester.token, [review, organization, firstAdmin, orgAudit])).status, 403);
assert.equal((await commit(admin.token, [review])).status, 403);
assert.equal((await commit(admin.token, [review, organization, orgAudit])).status, 403);
const approval = await commit(admin.token, [review, organization, firstAdmin, orgAudit]);
if (approval.status !== 200) throw new Error(`Organization approval failed: ${await approval.text()}`);
await seed(`rescueMembers/${member.uid}`, {
  name: "Member", email: member.email, organizationId: requester.uid,
  role: "RESCUE_MEMBER", verificationStatus: "PENDING", isActive: false,
});
const memberReview = put(`rescueMembers/${member.uid}`, {
  verificationStatus: "APPROVED", isActive: true,
}, null, true);
const memberAudit = put(`auditEvents/membership_${member.uid}`, {
  actorUid: requester.uid, action: "MEMBER_APPROVED", targetId: member.uid, organizationId: requester.uid,
}, "createdAt");
assert.equal((await commit(outsider.token, [memberReview, memberAudit])).status, 403);
assert.equal((await commit(requester.token, [memberReview])).status, 403);
const result = await commit(requester.token, [memberReview, memberAudit]);
if (result.status !== 200) throw new Error(`Member approval failed: ${await result.text()}`);
assert.equal((await commit(requester.token, [memberAudit])).status, 403);
await seed(`organizations/${otherAdmin.uid}`, { name: "Other", verificationStatus: "VERIFIED", isActive: true });
await seed(`rescueMembers/${otherAdmin.uid}`, {
  organizationId: otherAdmin.uid, role: "ORGANIZATION_ADMIN", verificationStatus: "APPROVED", isActive: true,
});
await seed(`rescueMembers/${outsider.uid}`, {
  organizationId: requester.uid, role: "RESCUE_MEMBER", verificationStatus: "PENDING", isActive: false,
});
const crossReview = put(`rescueMembers/${outsider.uid}`, { verificationStatus: "APPROVED", isActive: true }, null, true);
const crossAudit = put(`auditEvents/membership_${outsider.uid}`, {
  actorUid: otherAdmin.uid, action: "MEMBER_APPROVED", targetId: outsider.uid, organizationId: otherAdmin.uid,
}, "createdAt");
assert.equal((await commit(otherAdmin.token, [crossReview, crossAudit])).status, 403);
const rejectedRequest = put(`organizationRequests/${rejected.uid}`, {
  name: "Rescue B", requesterName: "Contact", email: rejected.email, status: "PENDING",
}, "createdAt");
assert.equal((await commit(rejected.token, [rejectedRequest])).status, 200);
const rejection = put(`organizationRequests/${rejected.uid}`, {
  status: "REJECTED", reviewedBy: admin.uid,
}, "reviewedAt", true);
const rejectionAudit = put(`auditEvents/organization_${rejected.uid}`, {
  actorUid: admin.uid, action: "ORG_REJECTED", targetId: rejected.uid, organizationId: rejected.uid,
}, "createdAt");
assert.equal((await commit(admin.token, [rejection, rejectionAudit])).status, 200);
assert.equal((await commit(admin.token, [rejection, rejectionAudit])).status, 403);
function accessChange(kind, targetId, active, eventId, actorUid = admin.uid) {
  const organizationId = kind === "organization" ? targetId : requester.uid;
  const action = (kind === "organization" ? "ORG_" : "ACCOUNT_") + (active ? "RESTORED" : "SUSPENDED");
  return [
    put(`${kind === "organization" ? "organizations" : "rescueMembers"}/${targetId}`,
      { isActive: active, auditEventId: eventId }, null, true),
    put(`auditEvents/${eventId}`, { actorUid, action, targetId, organizationId }, "createdAt"),
  ];
}
const suspendOrg = accessChange("organization", requester.uid, false, "suspend-org");
assert.equal((await commit(admin.token, [suspendOrg[0]])).status, 403);
assert.equal((await commit(requester.token, suspendOrg)).status, 403);
assert.equal((await commit(admin.token, accessChange("organization", requester.uid, false, "forged", requester.uid))).status, 403);
assert.equal((await commit(admin.token, [suspendOrg[1]])).status, 403);
const suspended = await commit(admin.token, suspendOrg);
if (suspended.status !== 200) throw new Error(`Organization suspension failed: ${await suspended.text()}`);
const memberRead = await fetch(`${api}/rescueMembers/${member.uid}`, {
  headers: { Authorization: `Bearer ${requester.token}` },
});
assert.equal(memberRead.status, 403);
assert.equal((await commit(admin.token, accessChange("organization", requester.uid, true, "restore-org"))).status, 200);
const suspendMember = accessChange("account", member.uid, false, "suspend-member");
assert.equal((await commit(requester.token, suspendMember)).status, 403);
assert.equal((await commit(admin.token, [suspendMember[0]])).status, 403);
assert.equal((await commit(admin.token, suspendMember)).status, 200);
assert.equal((await commit(admin.token, accessChange("account", member.uid, true, "restore-member"))).status, 200);
const roleChange = put(`rescueMembers/${member.uid}`, { role: "ORGANIZATION_ADMIN" }, null, true);
assert.equal((await commit(admin.token, [roleChange])).status, 403);
console.log("Organization provisioning, member approval, suspension, restoration and audit protections passed.");
