import { useState } from "react";
import { doc, runTransaction, serverTimestamp, type Timestamp } from "firebase/firestore";
import { db } from "./firebase";
import { label, type Translate } from "./localization";
import { useLiveDocument, useLiveRows } from "./liveRows";

const statuses = ["PENDING", "ACCEPTED", "RESPONDING", "RESOLVED", "CANCELLED"];
const reviews = ["UNFLAGGED", "UNDER_REVIEW", "CLEARED", "CONFIRMED_FAKE"];
const types = ["flood", "fire", "earthquake", "landslide", "storm", "other"];

type Sos = {
  id: string; ownerUid: string; description: string; originalTranscript: string | null;
  emergencyType: string | null; peopleAffected: number | null;
  peopleBreakdown?: Record<string, number>; locationDescription: string | null;
  locationAddress?: Record<string, string>; gps: { latitude: number; longitude: number; accuracyMeters: number; capturedAt: Timestamp } | null;
  status: string; reviewStatus: string; assignedOrganizationId: string | null; assignedMemberUid: string | null;
  createdAt: Timestamp; updatedAt: Timestamp; acceptedAt?: Timestamp; respondingAt?: Timestamp; resolvedAt?: Timestamp; cancelledAt?: Timestamp;
};
type Flag = { id: string; flaggedBy: string; organizationId: string; reason: string; createdAt: Timestamp };
export type Audit = { id: string; actorUid: string; action: string; targetId: string; organizationId: string | null; reason?: string; createdAt: Timestamp };

export function dateText(value: Timestamp | undefined, t: Translate) {
  return value?.toDate().toLocaleString(t("en", "my")) ?? t("Time unavailable", "အချိန် မရရှိနိုင်");
}

function State({ state, t }: { state: string; t: Translate }) {
  return state === "ready" ? null : <p role="status">{state === "loading"
    ? t("Waiting for server data…", "ဆာဗာအချက်အလက် စောင့်ဆိုင်းနေသည်…")
    : t("Data unavailable. Check your access and connection.", "အချက်အလက် မရနိုင်ပါ။ ဝင်ရောက်ခွင့်နှင့် ချိတ်ဆက်မှု စစ်ဆေးပါ။")}</p>;
}

function Badge({ value, t }: { value: string; t: Translate }) {
  return <span className={`badge badge-${value.toLowerCase()}`}>{label(value, t)}</span>;
}

export function SosPortal({ t, uid, queue, organizations, members }: {
  t: Translate; uid: string; queue: boolean;
  organizations: Record<string, string>; members: Record<string, string>;
}) {
  const { rows, state } = useLiveRows<Sos>("sosRequests");
  const [status, setStatus] = useState("");
  const [review, setReview] = useState("");
  const [emergency, setEmergency] = useState("");
  const [search, setSearch] = useState("");
  const [selectedId, setSelectedId] = useState<string | null>(null);
  const selected = rows.find((row) => row.id === selectedId);
  const visible = rows.filter((row) =>
    (!queue || row.reviewStatus === "UNDER_REVIEW") &&
    (queue || !review || row.reviewStatus === review) &&
    (!status || row.status === status) &&
    (!emergency || (emergency === "unknown" ? !row.emergencyType : row.emergencyType === emergency)) &&
    (!search.trim() || [row.id, row.description, row.locationDescription, ...Object.values(row.locationAddress ?? {})]
      .some((value) => value?.toLowerCase().includes(search.trim().toLowerCase()))))
    .sort((a, b) => b.createdAt.toMillis() - a.createdAt.toMillis());
  const orgName = (id: string | null) => id ? organizations[id] ?? id : t("Unassigned", "တာဝန်မသတ်မှတ်ရသေး");
  const memberName = (id: string | null) => id ? members[id] ?? id : t("Unassigned", "တာဝန်မသတ်မှတ်ရသေး");

  return <>
    <div className="page-heading">
      <h2>{queue ? t("Suspicious SOS review", "သံသယရှိ SOS စိစစ်မှု") : t("SOS monitoring", "SOS စောင့်ကြည့်မှု")}</h2>
      <p className="note">{queue ? t("Inspect reports and flag reasons before deciding.", "ဆုံးဖြတ်ချက်မချမီ အစီရင်ခံစာနှင့် တိုင်ကြားရသည့် အကြောင်းရင်းများကို စစ်ဆေးပါ။")
        : t("Live response status across all organizations.", "အဖွဲ့အစည်းအားလုံး၏ ကယ်ဆယ်ရေးအခြေအနေ။")}</p>
    </div>
    <State state={state} t={t} />
    {!queue && <div className="counts">
      {[["", t("All SOS", "SOS အားလုံး")], ...statuses.map((s) => [s, label(s, t)]),
        ["UNDER_REVIEW", label("UNDER_REVIEW", t)]].map(([key, title]) =>
        <button key={key} className={`count ${(key === "UNDER_REVIEW" ? review === key : status === key && !review) ? "selected" : ""}`}
          onClick={() => { setStatus(key === "UNDER_REVIEW" ? "" : key); setReview(key === "UNDER_REVIEW" ? key : ""); }}>
          <span>{title}</span><strong>{state === "ready" ? rows.filter((row) => !key || row.status === key || row.reviewStatus === key).length : "—"}</strong>
        </button>)}
    </div>}
    <div className="filters">
      <label>{t("Search reports", "SOS ရှာဖွေပါ")}<input value={search} onChange={(event) => setSearch(event.target.value)}
        placeholder={t("ID, description or location", "ID၊ ဖော်ပြချက် သို့မဟုတ် တည်နေရာ")} /></label>
      <label>{t("Response status", "ကယ်ဆယ်ရေး အခြေအနေ")}<select value={status} onChange={(event) => setStatus(event.target.value)}>
        <option value="">{t("All statuses", "အခြေအနေအားလုံး")}</option>{statuses.map((s) => <option key={s} value={s}>{label(s, t)}</option>)}
      </select></label>
      <label>{t("Emergency type", "ဘေးအန္တရာယ် အမျိုးအစား")}<select value={emergency} onChange={(event) => setEmergency(event.target.value)}>
        <option value="">{t("All types", "အမျိုးအစားအားလုံး")}</option>{types.map((s) => <option key={s} value={s}>{label(s, t)}</option>)}
        <option value="unknown">{label(null, t)}</option>
      </select></label>
      {!queue && <label>{t("Review status", "စိစစ်မှု အခြေအနေ")}<select value={review} onChange={(event) => setReview(event.target.value)}>
        <option value="">{t("All reviews", "စိစစ်မှုအားလုံး")}</option>{reviews.map((s) => <option key={s} value={s}>{label(s, t)}</option>)}
      </select></label>}
    </div>
    {state === "ready" && <p className="note">{visible.length} {t("matching SOS requests", "ကိုက်ညီသော SOS တောင်းဆိုချက်များ")}</p>}
    <div className="report-layout">
      <div className="report-list">
        {state === "ready" && !visible.length && <p>{t("No matching requests.", "ကိုက်ညီသော တောင်းဆိုချက် မရှိပါ။")}</p>}
        {visible.map((row) => <button className={`report-card ${selectedId === row.id ? "selected" : ""}`} key={row.id} onClick={() => setSelectedId(row.id)}>
          <div className="report-meta"><strong>{label(row.emergencyType, t)}</strong><Badge value={row.status} t={t} /></div>
          <p>{row.description}</p><small>{row.locationDescription ?? label(null, t)} · {dateText(row.createdAt, t)}</small>
          <div className="report-meta"><small>{orgName(row.assignedOrganizationId)}</small><Badge value={row.reviewStatus} t={t} /></div>
        </button>)}
      </div>
      {selected && <SosDetail key={selected.id} row={selected} t={t} uid={uid}
        organization={orgName(selected.assignedOrganizationId)} member={memberName(selected.assignedMemberUid)}
        orgName={orgName} memberName={memberName} close={() => setSelectedId(null)} />}
      {!selected && visible.length > 0 && <div className="detail empty">{t("Select an SOS to see its details.", "အသေးစိတ်ကြည့်ရန် SOS တစ်ခုရွေးပါ။")}</div>}
    </div>
  </>;
}

function SosDetail({ row, t, uid, organization, member, orgName, memberName, close }: {
  row: Sos; t: Translate; uid: string; organization: string; member: string;
  orgName: (id: string) => string; memberName: (id: string) => string; close: () => void;
}) {
  const flags = useLiveRows<Flag>(row.reviewStatus === "UNFLAGGED" ? null : `sosRequests/${row.id}/flags`);
  const finalized = row.reviewStatus === "CLEARED" || row.reviewStatus === "CONFIRMED_FAKE";
  const decision = useLiveDocument<Audit>(finalized ? `auditEvents/sos_review_${row.id}` : null);
  const [reason, setReason] = useState("");
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState(false);
  const [saved, setSaved] = useState(false);
  const unknown = label(null, t);
  const steps = row.status === "CANCELLED" ? ["PENDING", "CANCELLED"] :
    statuses.slice(0, Math.max(1, statuses.indexOf(row.status) + 1));
  const times: Record<string, Timestamp | undefined> = {
    PENDING: row.createdAt, ACCEPTED: row.acceptedAt, RESPONDING: row.respondingAt, RESOLVED: row.resolvedAt, CANCELLED: row.cancelledAt,
  };
  const groups = [["children", t("Children", "ကလေး")], ["adults", t("Adults", "လူကြီး")], ["elderly", t("Elders", "သက်ကြီးရွယ်အို")],
    ["men", t("Men", "အမျိုးသား")], ["women", t("Women", "အမျိုးသမီး")]];
  async function decide(outcome: "CLEARED" | "CONFIRMED_FAKE") {
    if (busy || reason.trim().length < 3 || flags.state !== "ready" || !flags.rows.length) return;
    if (!window.confirm(t(`Record decision: ${label(outcome, t)}?`, `ဆုံးဖြတ်ချက် မှတ်တမ်းတင်မလား။ ${label(outcome, t)}`))) return;
    setBusy(true); setError(false); setSaved(false);
    try {
      const ref = doc(db, "sosRequests", row.id);
      const event = doc(db, "auditEvents", `sos_review_${row.id}`);
      await runTransaction(db, async (transaction) => {
        const current = await transaction.get(ref);
        if (current.data()?.reviewStatus !== "UNDER_REVIEW") throw new Error("Review has changed");
        transaction.update(ref, { reviewStatus: outcome, updatedAt: serverTimestamp() });
        transaction.set(event, { actorUid: uid, action: outcome === "CLEARED" ? "SOS_CLEARED" : "SOS_CONFIRMED_FAKE",
          targetId: row.id, organizationId: null, reason: reason.trim(), createdAt: serverTimestamp() });
      });
      setSaved(true); setReason("");
    } catch { setError(true); } finally { setBusy(false); }
  }

  return <aside className="detail" aria-label={t("SOS detail", "SOS အသေးစိတ်")}>
    <div className="report-meta"><h3>{t("SOS detail", "SOS အသေးစိတ်")}</h3><button className="secondary" onClick={close}>{t("Close", "ပိတ်ပါ")}</button></div>
    <p className="identifier">{row.id}</p>
    <div className="report-meta"><Badge value={row.status} t={t} /><Badge value={row.reviewStatus} t={t} /></div>
    <h4>{t("Reviewed description", "စစ်ဆေးထားသော ဖော်ပြချက်")}</h4><p className="preserve">{row.description}</p>
    <h4>{t("Original transcript", "မူရင်း အသံဖော်ပြချက်")}</h4><p className="preserve">{row.originalTranscript ?? unknown}</p>
    <dl>
      <dt>{t("Emergency type", "ဘေးအန္တရာယ် အမျိုးအစား")}</dt><dd>{label(row.emergencyType, t)}</dd>
      <dt>{t("People affected", "ဘေးသင့်သူ အရေအတွက်")}</dt><dd>{row.peopleAffected ?? unknown}</dd>
      {groups.map(([key, title]) => <div key={key}><dt>{title}</dt><dd>{row.peopleBreakdown?.[key] ?? unknown}</dd></div>)}
      <dt>{t("Mentioned location", "ဖော်ပြထားသော တည်နေရာ")}</dt><dd>{row.locationDescription ?? unknown}</dd>
      <dt>{t("Reviewed address", "စစ်ဆေးထားသော လိပ်စာ")}</dt><dd>{["region", "township", "ward", "street"].map((key) => row.locationAddress?.[key]).filter(Boolean).join(" · ") || unknown}</dd>
      <dt>{t("GPS coordinates", "GPS တည်နေရာ")}</dt><dd>{row.gps ? `${row.gps.latitude}, ${row.gps.longitude} (±${row.gps.accuracyMeters} m)` : unknown}</dd>
      {row.gps && <><dt>{t("GPS captured", "GPS ရယူချိန်")}</dt><dd>{dateText(row.gps.capturedAt, t)}</dd></>}
      <dt>{t("Assigned organization", "တာဝန်ပေးထားသော အဖွဲ့အစည်း")}</dt><dd>{organization}{row.assignedOrganizationId && row.assignedOrganizationId !== organization && <small>{row.assignedOrganizationId}</small>}</dd>
      <dt>{t("Assigned responder", "တာဝန်ပေးထားသော ကယ်ဆယ်သူ")}</dt><dd>{member}{row.assignedMemberUid && row.assignedMemberUid !== member && <small>{row.assignedMemberUid}</small>}</dd>
      <dt>{t("Latest update", "နောက်ဆုံး အပ်ဒိတ်")}</dt><dd>{dateText(row.updatedAt, t)}</dd>
    </dl>
    <h4>{t("Response history", "ကယ်ဆယ်ရေး မှတ်တမ်း")}</h4>
    <ol className="timeline">{steps.map((step) => <li key={step}><strong>{label(step, t)}</strong><small>{dateText(times[step], t)}</small></li>)}</ol>
    {row.reviewStatus !== "UNFLAGGED" && <>
      <h4>{t("Flag reasons", "တိုင်ကြားရသည့် အကြောင်းရင်းများ")}</h4>
      <State state={flags.state} t={t} />
      {flags.state === "ready" && flags.rows.length === 0 && <p>{t("No flags found.", "တိုင်ကြားချက် မတွေ့ပါ။")}</p>}
      {[...flags.rows].sort((a, b) => b.createdAt.toMillis() - a.createdAt.toMillis()).map((flag) => <div className="flag" key={flag.id}>
        <p className="preserve">{flag.reason}</p><small>{memberName(flag.flaggedBy)} · {orgName(flag.organizationId)} · {dateText(flag.createdAt, t)}</small>
      </div>)}
    </>}
    {finalized && <>
      <h4>{t("Review decision", "စိစစ်ဆုံးဖြတ်ချက်")}</h4>
      <State state={decision.state} t={t} />
      {decision.state === "ready" && (decision.data ? <dl>
        <dt>{t("Decision reason", "ဆုံးဖြတ်ရသည့် အကြောင်းရင်း")}</dt><dd className="preserve">{decision.data.reason ?? unknown}</dd>
        <dt>{t("Reviewer UID", "စိစစ်သူ UID")}</dt><dd>{decision.data.actorUid}</dd>
        <dt>{t("Decided at", "ဆုံးဖြတ်ချိန်")}</dt><dd>{dateText(decision.data.createdAt, t)}</dd>
      </dl> : <p>{t("Decision details unavailable.", "ဆုံးဖြတ်ချက် အသေးစိတ် မရရှိနိုင်ပါ။")}</p>)}
    </>}
    {saved && <p role="status">{t("Review decision saved.", "စိစစ်ဆုံးဖြတ်ချက် မှတ်တမ်းတင်ပြီး။")}</p>}
    {error && <p role="alert" className="error">{t("Decision could not be saved. Check current status and try again.", "ဆုံးဖြတ်ချက် မသိမ်းနိုင်ပါ။ လက်ရှိအခြေအနေ စစ်ဆေးပြီး ထပ်ကြိုးစားပါ။")}</p>}
    {row.reviewStatus === "UNDER_REVIEW" && <div className="decision">
      <h4>{t("Human review decision", "လူဖြင့် စိစစ်ဆုံးဖြတ်ချက်")}</h4>
      <p>{t("The decision preserves the response status and assignment.", "ဆုံးဖြတ်ချက်သည် ကယ်ဆယ်ရေးအခြေအနေနှင့် တာဝန်ပေးမှုကို ဆက်လက်ထိန်းထားပါမည်။")}</p>
      <label>{t("Decision reason (3–500 characters)", "ဆုံးဖြတ်ရသည့် အကြောင်းရင်း (စာလုံး ၃–၅၀၀)")}<textarea value={reason} maxLength={500} onChange={(event) => setReason(event.target.value)} /></label>
      <div className="actions">
        <button disabled={busy || reason.trim().length < 3 || flags.state !== "ready" || !flags.rows.length} onClick={() => void decide("CLEARED")}>{t("Clear report", "စိစစ်ပြီး အတည်ပြု")}</button>
        <button className="danger" disabled={busy || reason.trim().length < 3 || flags.state !== "ready" || !flags.rows.length} onClick={() => void decide("CONFIRMED_FAKE")}>{t("Confirm fake", "အတုအဖြစ် အတည်ပြု")}</button>
      </div>
    </div>}
  </aside>;
}

export function AuditTrail({ t }: { t: Translate }) {
  const { rows, state } = useLiveRows<Audit>("auditEvents");
  const [action, setAction] = useState("");
  const [search, setSearch] = useState("");
  const visible = rows.filter((row) => (!action || row.action === action) &&
    [row.actorUid, row.targetId, row.organizationId, row.reason].some((value) => value?.toLowerCase().includes(search.trim().toLowerCase())))
    .sort((a, b) => b.createdAt.toMillis() - a.createdAt.toMillis());
  return <>
    <h2>{t("Administrative audit trail", "စီမံခန့်ခွဲမှု မှတ်တမ်း")}</h2>
    <State state={state} t={t} />
    <div className="filters">
      <label>{t("Action", "လုပ်ဆောင်ချက်")}<select value={action} onChange={(e) => setAction(e.target.value)}><option value="">{t("All actions", "လုပ်ဆောင်ချက်အားလုံး")}</option>
        {[...new Set(rows.map((row) => row.action))].sort().map((value) => <option key={value} value={value}>{label(value, t)}</option>)}</select></label>
      <label>{t("Search actor, target or reason", "လုပ်ဆောင်သူ၊ ရည်ရွယ်ချက် သို့မဟုတ် အကြောင်းရင်း ရှာပါ")}<input value={search} onChange={(e) => setSearch(e.target.value)} /></label>
    </div>
    {state === "ready" && !visible.length && <p>{t("No matching audit events.", "ကိုက်ညီသော မှတ်တမ်း မရှိပါ။")}</p>}
    {visible.map((row) => <article key={row.id}>
      <div className="report-meta"><strong>{label(row.action, t)}</strong><small>{dateText(row.createdAt, t)}</small></div>
      <dl><dt>{t("Actor UID", "လုပ်ဆောင်သူ UID")}</dt><dd>{row.actorUid}</dd><dt>{t("Target ID", "ရည်ရွယ်ချက် ID")}</dt><dd>{row.targetId}</dd>
        {row.organizationId && <><dt>{t("Organization ID", "အဖွဲ့အစည်း ID")}</dt><dd>{row.organizationId}</dd></>}
        {row.reason && <><dt>{t("Decision reason", "ဆုံးဖြတ်ရသည့် အကြောင်းရင်း")}</dt><dd className="preserve">{row.reason}</dd></>}</dl>
    </article>)}
  </>;
}
