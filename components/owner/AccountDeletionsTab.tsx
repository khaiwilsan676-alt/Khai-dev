"use client";

import React, { useCallback, useEffect, useState } from "react";
import { apiUrl } from "@/src/lib/api";

type DeletionRequest = {
  _id: string;
  accountId: string;
  email: string;
  reason?: string;
  status: string;
  createdAt: number;
  eligibleAt: number;
};

export default function AccountDeletionsTab({ ownerSessionToken }: { ownerSessionToken: string }) {
  const [rows, setRows] = useState<DeletionRequest[]>([]);
  const [loading, setLoading] = useState(true);
  const [busyId, setBusyId] = useState("");
  const [error, setError] = useState("");

  const load = useCallback(async () => {
    setLoading(true);
    setError("");
    try {
      const response = await fetch(apiUrl("/api/owner/account-deletions/list"), {
        method: "POST",
        headers: { "Content-Type": "application/json", Accept: "application/json" },
        cache: "no-store",
        body: JSON.stringify({ token: ownerSessionToken }),
      });
      const result = await response.json().catch(() => ({}));
      if (!response.ok) throw new Error(result.error || "Could not load deletion requests.");
      setRows(Array.isArray(result.requests) ? result.requests.filter((row: DeletionRequest) => row.status !== "rejected") : []);
    } catch (e: any) {
      setError(e?.message || "Could not load deletion requests.");
    } finally {
      setLoading(false);
    }
  }, [ownerSessionToken]);

  useEffect(() => { void load(); }, [load]);

  const act = async (row: DeletionRequest, action: "delete" | "reject") => {
    const prompt = action === "delete"
      ? `Permanently delete account record for ${row.accountId}? This cannot be undone.`
      : `Reject the deletion request for ${row.accountId}?`;
    if (!window.confirm(prompt)) return;
    setBusyId(row._id);
    setError("");
    try {
      const response = await fetch(apiUrl("/api/owner/account-deletions/action"), {
        method: "POST",
        headers: { "Content-Type": "application/json", Accept: "application/json" },
        cache: "no-store",
        body: JSON.stringify({ token: ownerSessionToken, requestId: row._id, action }),
      });
      const result = await response.json().catch(() => ({}));
      if (!response.ok) throw new Error(result.error || "Action failed.");
      await load();
    } catch (e: any) {
      setError(e?.message || "Action failed.");
    } finally {
      setBusyId("");
    }
  };

  const date = (value: number) => value ? new Date(value).toLocaleString() : "—";

  return (
    <div className="h-full w-full overflow-y-auto p-4 md:p-6">
      <div className="mx-auto max-w-6xl">
        <div className="mb-5 flex flex-wrap items-center justify-between gap-3">
          <div>
            <h1 className="text-xl font-bold text-slate-900">Account Deletions</h1>
            <p className="mt-1 text-sm text-slate-500">Account deletion requests submitted from the public Zyora page.</p>
          </div>
          <button onClick={() => void load()} className="rounded-lg border border-slate-200 bg-white px-4 py-2 text-sm font-semibold text-slate-700 hover:bg-slate-50">Refresh</button>
        </div>
        {error && <div className="mb-4 rounded-lg border border-red-200 bg-red-50 p-3 text-sm text-red-700">{error}</div>}
        {loading ? <div className="rounded-xl bg-white p-8 text-center text-sm text-slate-500">Loading requests…</div> :
          rows.length === 0 ? <div className="rounded-xl border border-slate-200 bg-white p-10 text-center text-sm text-slate-500">No account deletion requests.</div> :
          <div className="space-y-3">
            {rows.map((row) => {
              const eligible = Number(row.eligibleAt || 0) <= Date.now();
              return (
                <article key={row._id} className="rounded-xl border border-slate-200 bg-white p-4 shadow-sm">
                  <div className="flex flex-wrap items-start justify-between gap-3">
                    <div className="min-w-0">
                      <div className="flex flex-wrap items-center gap-2">
                        <span className="font-bold text-slate-900">ID: {row.accountId}</span>
                        <span className={`rounded-full px-2.5 py-1 text-xs font-semibold ${row.status === "pending" ? "bg-amber-100 text-amber-800" : row.status === "deleted" ? "bg-rose-100 text-rose-700" : "bg-slate-100 text-slate-600"}`}>{row.status}</span>
                      </div>
                      <p className="mt-2 break-all text-sm text-slate-700">{row.email}</p>
                      {row.reason && <p className="mt-2 text-sm text-slate-500">Reason: {row.reason}</p>}
                      <p className="mt-2 text-xs text-slate-400">Requested: {date(row.createdAt)}</p>
                      <p className="text-xs text-slate-400">Eligible for deletion: {date(row.eligibleAt)}</p>
                    </div>
                    {row.status === "pending" && (
                      <div className="flex flex-wrap gap-2">
                        <button disabled={busyId === row._id} onClick={() => void act(row, "reject")} className="rounded-lg border border-slate-300 px-3 py-2 text-xs font-semibold text-slate-700 disabled:opacity-50">Reject</button>
                        <button disabled={!eligible || busyId === row._id} title={!eligible ? "Available after the 7-day recovery period" : "Permanently delete account record"} onClick={() => void act(row, "delete")} className="rounded-lg bg-red-600 px-3 py-2 text-xs font-semibold text-white disabled:cursor-not-allowed disabled:opacity-40">{busyId === row._id ? "Working…" : "Delete account"}</button>
                      </div>
                    )}
                  </div>
                  {row.status === "pending" && !eligible && <p className="mt-3 text-xs text-amber-700">Deletion is locked during the 7-day recovery period.</p>}
                </article>
              );
            })}
          </div>}
      </div>
    </div>
  );
}
