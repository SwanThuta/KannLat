import assert from "node:assert/strict";
import { randomUUID } from "node:crypto";

// Run only against the demo project in the local Firebase Emulator Suite.
const root = "projects/demo-kannlat/databases/(default)/documents";
const api = `http://127.0.0.1:8080/v1/${root}`;
const auth = "http://127.0.0.1:9099/identitytoolkit.googleapis.com/v1/accounts:signUp?key=demo-key";

async function account(staff = false) {
  const response = await fetch(auth, {
    method: "POST", headers: { "Content-Type": "application/json" },
    body: JSON.stringify({
      ...(staff ? { email: `${randomUUID()}@example.com`, password: "emulator-password" } : {}),
      returnSecureToken: true,
    }),
  });
  assert.equal(response.status, 200, await response.clone().text());
  const { localId: uid, idToken: token } = await response.json();
  return { uid, token };
}
function value(v) {
  if (v === null) return { nullValue: null };
  if (v instanceof Date) return { timestampValue: v.toISOString() };
  if (typeof v === "string") return { stringValue: v };
  if (typeof v === "boolean") return { booleanValue: v };
  if (typeof v === "number") return Number.isInteger(v) ? { integerValue: String(v) } : { doubleValue: v };
  return { mapValue: { fields: fields(v) } };
}
function fields(data) { return Object.fromEntries(Object.entries(data).map(([k, v]) => [k, value(v)])); }
function write(path, data, timestamps = [], update = false) {
  return {
    update: { name: `${root}/${path}`, fields: fields(data) },
    ...(update ? { updateMask: { fieldPaths: Object.keys(data) } } : { currentDocument: { exists: false } }),
    ...(timestamps.length ? { updateTransforms: timestamps.map((fieldPath) => ({ fieldPath, setToServerValue: "REQUEST_TIME" })) } : {}),
  };
}
async function commit(token, writes) {
  return fetch(`${api}:commit`, {
    method: "POST", headers: { "Content-Type": "application/json", Authorization: `Bearer ${token}` },
    body: JSON.stringify({ writes }),
  });
}
async function expect(response, status, label) {
  assert.equal(response.status, status, `${label}: ${await response.clone().text()}`);
}
async function seed(path, data) { await expect(await commit("owner", [write(path, data)]), 200, `seed ${path}`); }
async function read(token, id) {
  return fetch(`${api}/sosRequests/${id}`, { headers: { Authorization: `Bearer ${token}` } });
}
async function query(token, field, match) {
  return fetch(`${api}:runQuery`, {
    method: "POST", headers: { "Content-Type": "application/json", Authorization: `Bearer ${token}` },
    body: JSON.stringify({ structuredQuery: {
      from: [{ collectionId: "sosRequests" }],
      ...(field ? { where: { fieldFilter: { field: { fieldPath: field }, op: "EQUAL", value: value(match) } } } : {}),
    } }),
  });
}
const owner = await account();
const stranger = await account();
const responder = await account(true);
const otherResponder = await account(true);
const pending = await account(true);
const suspended = await account(true);
const admin = await account(true);
const orgA = `org-a-${randomUUID()}`;
const orgB = `org-b-${randomUUID()}`;
const orgSuspended = `org-suspended-${randomUUID()}`;
await seed(`organizations/${orgA}`, { verificationStatus: "VERIFIED", isActive: true });
await seed(`organizations/${orgB}`, { verificationStatus: "VERIFIED", isActive: true });
await seed(`organizations/${orgSuspended}`, { verificationStatus: "VERIFIED", isActive: false });
for (const [user, organizationId, verificationStatus, isActive] of [
  [responder, orgA, "APPROVED", true], [otherResponder, orgB, "APPROVED", true],
  [pending, orgA, "PENDING", false], [suspended, orgSuspended, "APPROVED", true],
]) {
  await seed(`rescueMembers/${user.uid}`, { organizationId, role: "RESCUE_MEMBER", verificationStatus, isActive });
}
await seed(`admins/${admin.uid}`, { role: "PLATFORM_ADMIN", isActive: true });
const id = `${owner.uid}_${randomUUID()}`;
const data = {
  schemaVersion: 1, ownerUid: owner.uid, originalTranscript: null, description: "Water has entered our home.",
  emergencyType: "flood", peopleAffected: null, locationDescription: "Village school",
  locationAddress: { region: "ရန်ကုန်တိုင်းဒေသကြီး / Yangon Region", township: "ကမာရွတ်မြို့နယ် / Kamayut Township" },
  gps: { latitude: 16.8, longitude: 96.15, accuracyMeters: 12.5, capturedAt: new Date() },
  status: "PENDING", reviewStatus: "UNFLAGGED", assignedOrganizationId: null, assignedMemberUid: null,
};
const create = (docId, body) => write(`sosRequests/${docId}`, body, ["createdAt", "updatedAt"]);
const withGroups = { ...data, schemaVersion: 2, peopleAffected: 3,
  peopleBreakdown: { children: 1, adults: 1, elderly: 1, men: 1, women: 2 } };
for (const [body, expected] of [
  [withGroups, 200],
  [{ ...withGroups, peopleBreakdown: { children: -1 } }, 403],
  [{ ...withGroups, peopleBreakdown: { children: 4 } }, 403],
  [{ ...withGroups, peopleBreakdown: { men: 2, women: 2 } }, 403],
  [{ ...withGroups, peopleBreakdown: { unknown: 1 } }, 403],
  [{ ...withGroups, schemaVersion: 1 }, 403],
  [{ ...data, schemaVersion: 2 }, 403],
]) {
  const groupId = `${owner.uid}_${randomUUID()}`;
  await expect(await commit(owner.token, [create(groupId, body)]), expected, "group breakdown validation");
}
await expect(await read(owner.token, id), 404, "owner may check missing request");
await expect(await read(stranger.token, id), 403, "stranger cannot check another owner's request");
await expect(await commit(stranger.token, [create(id, data)]), 403, "wrong owner");
await expect(await commit(responder.token, [create(id, data)]), 403, "staff cannot submit as citizen");
for (const changes of [
  { ownerUid: stranger.uid }, { status: "ACCEPTED" }, { reviewStatus: "CONFIRMED_FAKE" },
  { assignedOrganizationId: orgA }, { description: "" }, { extra: true },
  { peopleAffected: -1 }, { emergencyType: "invalid" },
  { gps: { ...data.gps, latitude: 91 } }, { gps: { ...data.gps, accuracyMeters: -1 } },
  { locationAddress: { township: "Kamayut", invented: true } },
  { locationAddress: { ward: "x".repeat(201) } },
]) {
  const testId = `${owner.uid}_${randomUUID()}`;
  await expect(await commit(owner.token, [create(testId, { ...data, ...changes })]), 403, "invalid create");
}
const attempts = await Promise.all([
  commit(owner.token, [create(id, data)]), commit(owner.token, [create(id, data)]),
]);
assert.equal(attempts.filter((r) => r.status === 200).length, 1, "one create wins for a stable ID");
assert.ok(attempts.some((r) => [403, 409].includes(r.status)), "duplicate is rejected");
for (const user of [owner, responder, otherResponder, admin]) await expect(await read(user.token, id), 200, "authorized read");
for (const user of [stranger, pending, suspended]) await expect(await read(user.token, id), 403, "unauthorized read");
await expect(await query(owner.token, "ownerUid", owner.uid), 200, "owner history query");
await expect(await query(owner.token), 403, "unrestricted public query");
await expect(await query(responder.token, "status", "PENDING"), 200, "responder pending queue");
await expect(await query(pending.token, "status", "PENDING"), 403, "pending member queue");
const cancel = write(`sosRequests/${id}`, { status: "CANCELLED" }, ["updatedAt"], true);
await expect(await commit(stranger.token, [cancel]), 403, "other citizen cannot cancel");
await expect(await commit(responder.token, [cancel]), 403, "responder cannot cancel in this milestone");
const tamper = write(`sosRequests/${id}`, { status: "CANCELLED", description: "Changed" }, ["updatedAt"], true);
await expect(await commit(owner.token, [tamper]), 403, "cancel cannot alter report");
await expect(await commit(owner.token, [cancel]), 200, "owner cancels pending request");
await expect(await commit(owner.token, [cancel]), 403, "cancel cannot repeat");
await expect(await read(owner.token, id), 200, "owner reads cancelled request");
await expect(await read(responder.token, id), 403, "cancelled request leaves queue");

const raceId = `${owner.uid}_${randomUUID()}`;
await expect(await commit(owner.token, [create(raceId, withGroups)]), 200, "create assignment candidate");
const accept = (docId, member, org, extra = {}) => write(`sosRequests/${docId}`, {
  status: "ACCEPTED", assignedOrganizationId: org, assignedMemberUid: member.uid, ...extra,
}, ["updatedAt"], true);
await expect(await commit(pending.token, [accept(raceId, pending, orgA)]), 403, "pending cannot accept");
await expect(await commit(suspended.token, [accept(raceId, suspended, orgSuspended)]), 403, "suspended organization cannot accept");
await expect(await commit(owner.token, [accept(raceId, owner, orgA)]), 403, "public user cannot accept");
await expect(await commit(responder.token, [accept(raceId, responder, orgB)]), 403, "cannot assign another organization");
await expect(await commit(responder.token, [accept(raceId, otherResponder, orgA)]), 403, "cannot assign another member");
await expect(await commit(responder.token, [accept(raceId, responder, orgA, { description: "Tampered" })]), 403, "acceptance preserves report");
await expect(await commit(responder.token, [accept(id, responder, orgA)]), 403, "cancelled request cannot be accepted");
const racers = [[responder, orgA], [otherResponder, orgB]];
const results = await Promise.all(racers.map(([member, org]) =>
  commit(member.token, [accept(raceId, member, org)])));
assert.equal(results.filter(r => r.status === 200).length, 1, "exactly one acceptance wins");
assert.equal(results.filter(r => r.status === 403).length, 1, "second acceptance denied");
const winner = results.findIndex(r => r.status === 200);
const [winningMember, winningOrg] = racers[winner];
const [losingMember] = racers[1 - winner];
await expect(await read(winningMember.token, raceId), 200, "assigned organization reads");
await expect(await read(losingMember.token, raceId), 403, "other organization cannot read assignment");
await expect(await query(winningMember.token, "assignedOrganizationId", winningOrg), 200, "assigned organization query");
const assignedResponse = await read(owner.token, raceId);
await expect(assignedResponse, 200, "owner reads accepted request");
const assignedFields = (await assignedResponse.json()).fields;
assert.equal(assignedFields.status.stringValue, "ACCEPTED");
assert.equal(assignedFields.assignedMemberUid.stringValue, winningMember.uid);
assert.equal(assignedFields.assignedOrganizationId.stringValue, winningOrg);
await expect(await commit(owner.token, [write(`sosRequests/${raceId}`, { status: "CANCELLED" }, ["updatedAt"], true)]), 403, "owner cannot cancel accepted request");
const advance = (status, extra = {}) => write(`sosRequests/${raceId}`, { status, ...extra }, ["updatedAt"], true);
const colleague = await account(true);
await seed(`rescueMembers/${colleague.uid}`, { organizationId: winningOrg, role: "ORGANIZATION_ADMIN",
  verificationStatus: "APPROVED", isActive: true });
await expect(await read(colleague.token, raceId), 200, "same organization can read");
await expect(await commit(colleague.token, [advance("RESPONDING")]), 403, "only assigned member may advance");
await expect(await commit(losingMember.token, [advance("RESPONDING")]), 403, "other organization cannot advance");
await expect(await commit(owner.token, [advance("RESPONDING")]), 403, "owner cannot advance");
await expect(await commit(winningMember.token, [advance("RESOLVED")]), 403, "cannot skip responding");
await expect(await commit(winningMember.token, [advance("RESPONDING", { reviewStatus: "CONFIRMED_FAKE" })]), 403, "response cannot modify review status");
await expect(await commit(winningMember.token, [advance("RESPONDING", { assignedMemberUid: colleague.uid })]), 403, "response cannot reassign");
await expect(await commit(winningMember.token, [advance("RESPONDING")]), 200, "assigned responder starts response");
await expect(await commit(winningMember.token, [advance("ACCEPTED")]), 403, "cannot reverse response");
await expect(await commit(winningMember.token, [advance("RESPONDING")]), 403, "cannot repeat transition");
await expect(await commit("owner", [write(`rescueMembers/${winningMember.uid}`, { isActive: false }, [], true)]), 200, "suspend test responder");
await expect(await commit(winningMember.token, [advance("RESOLVED")]), 403, "suspended assignment cannot advance");
await expect(await commit("owner", [write(`rescueMembers/${winningMember.uid}`, { isActive: true }, [], true)]), 200, "restore test responder");
await expect(await commit(winningMember.token, [advance("RESOLVED")]), 200, "assigned responder resolves");
await expect(await commit(winningMember.token, [advance("RESPONDING")]), 403, "resolved status is terminal");
const finalReport = await read(owner.token, raceId);
await expect(finalReport, 200, "citizen reads resolved status");
assert.equal((await finalReport.json()).fields.status.stringValue, "RESOLVED");
const flaggedId = `${owner.uid}_${randomUUID()}`;
await expect(await commit(owner.token, [create(flaggedId, data)]), 200, "create report for review");
const flagWrite = (docId, member, organizationId, reason, extra = {}) =>
  write(`sosRequests/${docId}/flags/${member.uid}`, {
    flaggedBy: member.uid, organizationId, reason, ...extra,
  }, ["createdAt"]);
const openReview = (docId, extra = {}) =>
  write(`sosRequests/${docId}`, { reviewStatus: "UNDER_REVIEW", ...extra }, ["updatedAt"], true);
const flag = flagWrite(flaggedId, winningMember, winningOrg, "Conflicting incident details require review");
await expect(await commit(winningMember.token, [openReview(flaggedId)]), 403, "review requires a flag");
await expect(await commit(winningMember.token, [flag]), 403, "first flag requires review transition");
await expect(await commit(winningMember.token, [openReview(flaggedId), flagWrite(flaggedId, winningMember, winningOrg, "   ")]), 403, "reason cannot be blank");
await expect(await commit(winningMember.token, [openReview(flaggedId), flagWrite(flaggedId, winningMember, orgSuspended, "Reason")]), 403, "flag cannot spoof organization");
await expect(await commit(winningMember.token, [openReview(flaggedId, { status: "CANCELLED" }), flag]), 403, "flag cannot cancel SOS");
await expect(await commit(owner.token, [openReview(flaggedId), flagWrite(flaggedId, owner, winningOrg, "Reason")]), 403, "owner cannot flag");
await expect(await commit(pending.token, [openReview(flaggedId), flagWrite(flaggedId, pending, orgA, "Reason")]), 403, "pending staff cannot flag");
await expect(await commit(suspended.token, [openReview(flaggedId), flagWrite(flaggedId, suspended, orgSuspended, "Reason")]), 403, "suspended organization cannot flag");
await expect(await commit(winningMember.token, [openReview(flaggedId), flag]), 200, "atomic first flag");
const repeatFlag = await commit(winningMember.token, [flag]);
assert.ok([403, 409].includes(repeatFlag.status), "only one flag per member");
await expect(await commit(losingMember.token, [flagWrite(flaggedId, losingMember, racers[1 - winner][1], "Separate concern")]), 200, "second responder can flag ongoing review");
const reviewSnapshot = await read(owner.token, flaggedId);
await expect(reviewSnapshot, 200, "owner reads flagged request");
const reviewFields = (await reviewSnapshot.json()).fields;
assert.equal(reviewFields.status.stringValue, "PENDING");
assert.equal(reviewFields.reviewStatus.stringValue, "UNDER_REVIEW");
const available = await query(losingMember.token, "status", "PENDING");
await expect(available, 200, "flagged request stays available");
assert.ok((await available.json()).some(item => item.document?.name.endsWith("/" + flaggedId)));
const flagUri = `${api}/sosRequests/${flaggedId}/flags/${winningMember.uid}`;
const flagRead = token => fetch(flagUri, { headers: { Authorization: `Bearer ${token}` } });
await expect(await flagRead(admin.token), 200, "platform admin can read reason");
await expect(await flagRead(owner.token), 403, "citizen cannot read private flag");
await expect(await flagRead(losingMember.token), 403, "other responder cannot read flag reason");
await expect(await commit(winningMember.token, [write(`sosRequests/${flaggedId}/flags/${winningMember.uid}`,
  { reason: "Changed" }, [], true)]), 403, "flag is immutable");
await expect(await commit(winningMember.token, [write(`sosRequests/${flaggedId}`, { reviewStatus: "CONFIRMED_FAKE" }, ["updatedAt"], true)]), 403, "responder cannot decide review");
await expect(await commit(winningMember.token, [accept(flaggedId, winningMember, winningOrg)]), 200, "under-review report may be accepted");
await expect(await commit(winningMember.token, [write(`sosRequests/${flaggedId}`, { status: "RESPONDING" }, ["updatedAt"], true)]), 200, "under-review report may advance");
await expect(await commit(losingMember.token, [flagWrite(raceId, losingMember, racers[1 - winner][1], "Reason"), openReview(raceId)]), 403, "other organization cannot flag assigned report");
console.log("SOS submission, authorization, cancellation, concurrent acceptance, response transitions and flagging passed.");
