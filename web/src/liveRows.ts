import { useEffect, useState } from "react";
import { collection, doc, onSnapshot, type DocumentData } from "firebase/firestore";
import { db } from "./firebase";

type LiveRows<T> = { rows: T[]; state: "loading" | "ready" | "unavailable" };

export function useLiveRows<T extends DocumentData>(path: string | null): LiveRows<T & { id: string }> {
  const [result, setResult] = useState<LiveRows<T & { id: string }> & { path: string | null }>({
    rows: [], state: "loading", path: null,
  });
  useEffect(() => {
    if (!path) return;
    setResult({ rows: [], state: "loading", path });
    return onSnapshot(collection(db, path), { includeMetadataChanges: true }, (snapshot) => {
      if (snapshot.metadata.fromCache) {
        setResult({ rows: [], state: "loading", path });
      } else if (!snapshot.metadata.hasPendingWrites) {
        setResult({ rows: snapshot.docs.map((item) => ({ ...item.data(), id: item.id } as T & { id: string })),
          state: "ready", path });
      }
    }, () => setResult({ rows: [], state: "unavailable", path }));
  }, [path]);
  return result.path === path ? result : { rows: [], state: "loading" };
}

export function useLiveDocument<T extends DocumentData>(path: string | null) {
  const [result, setResult] = useState<{ path: string | null; state: "loading" | "ready" | "unavailable"; data: T | null }>({
    path: null, state: "loading", data: null,
  });
  useEffect(() => {
    if (!path) return;
    setResult({ path, state: "loading", data: null });
    return onSnapshot(doc(db, path), { includeMetadataChanges: true }, (snapshot) => {
      if (snapshot.metadata.fromCache) setResult({ path, state: "loading", data: null });
      else if (!snapshot.metadata.hasPendingWrites) setResult({ path, state: "ready", data: snapshot.exists() ? snapshot.data() as T : null });
    }, () => setResult({ path, state: "unavailable", data: null }));
  }, [path]);
  return result.path === path ? result : { state: "loading", data: null };
}
