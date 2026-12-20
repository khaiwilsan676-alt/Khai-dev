'use client';

import React, { useCallback, useEffect, useMemo, useState } from 'react';
import { RefreshCw, Search, X, Clock3, ReceiptText } from 'lucide-react';
import { apiUrl } from '@/src/lib/api';

type RechargeRow = {
  id: string;
  walletDocumentId: string;
  userId: string;
  userName: string;
  image: string;
  productId: string;
  rupees: number;
  coins: number;
  currentBalance: number;
  /** Historical MongoDB snapshot captured before this recharge was credited. */
  preRechargeBalance?: number | null;
  orderCoins: number;
  totalCoins: number;
  createdAt: number;
};

type RechargeDetail = {
  id: string;
  productId: string;
  rupees: number;
  coins: number;
  creditedCoins: number;
  createdAt: number;
};

const number = (value: unknown) => Math.max(0, Number(value) || 0);
const format = (value: unknown) => number(value).toLocaleString('en-IN');
const rechargeCacheKey = (token: string) => `zyora_owner_recharges_v1:${token.slice(0, 24)}`;
const rechargeInFlight = new Map<string, Promise<RechargeRow[]>>();

const dateTime = (value: number) => value
  ? new Date(value).toLocaleString('en-IN', { dateStyle: 'medium', timeStyle: 'short' })
  : '—';

export default function UserRechargeTab({ ownerSessionToken }: { ownerSessionToken: string }) {
  const [records, setRecords] = useState<RechargeRow[]>(() => {
    if (typeof window === 'undefined' || !ownerSessionToken) return [];
    try {
      const cached = sessionStorage.getItem(rechargeCacheKey(ownerSessionToken));
      const parsed = cached ? JSON.parse(cached) : null;
      return Array.isArray(parsed) ? parsed : [];
    } catch { return []; }
  });
  const [loading, setLoading] = useState(() => {
    if (typeof window === 'undefined' || !ownerSessionToken) return true;
    try {
      const cached = sessionStorage.getItem(rechargeCacheKey(ownerSessionToken));
      return !Array.isArray(cached ? JSON.parse(cached) : null);
    } catch { return true; }
  });
  const [error, setError] = useState('');
  const [query, setQuery] = useState('');
  const [selected, setSelected] = useState<RechargeRow | null>(null);
  const [history, setHistory] = useState<RechargeDetail[]>([]);
  const [historyLoading, setHistoryLoading] = useState(false);
  const [historyError, setHistoryError] = useState('');

  const loadRecords = useCallback(async (force = false) => {
    const key = rechargeCacheKey(ownerSessionToken);
    if (!force && typeof window !== 'undefined') {
      try {
        const cached = sessionStorage.getItem(key);
        const parsed = cached ? JSON.parse(cached) : null;
        if (Array.isArray(parsed)) {
          setRecords(parsed);
          setLoading(false);
          setError('');
          return;
        }
      } catch { /* Ignore a malformed/old cache and recover from MongoDB. */ }
    }
    if (rechargeInFlight.has(key)) {
      setLoading(records.length === 0);
      try { setRecords(await rechargeInFlight.get(key)!); } catch { /* original request reports the error */ }
      finally { setLoading(false); }
      return;
    }
    setLoading(records.length === 0);
    setError('');
    const request = (async () => {
      const response = await fetch(apiUrl('/api/owner/recharges/list'), {
        method: 'POST',
        headers: { 'Content-Type': 'application/json', Accept: 'application/json' },
        cache: 'no-store',
        body: JSON.stringify({ token: ownerSessionToken }),
      });
      const data = await response.json().catch(() => ({}));
      if (!response.ok) throw new Error(data?.error || 'Could not load recharge records.');
      const next = Array.isArray(data.records) ? data.records : [];
      try { sessionStorage.setItem(key, JSON.stringify(next)); } catch { /* Storage is optional. */ }
      return next;
    })();
    rechargeInFlight.set(key, request);
    try { setRecords(await request); }
    catch (err: any) { setError(err?.message || 'Could not load recharge records.'); }
    finally {
      if (rechargeInFlight.get(key) === request) rechargeInFlight.delete(key);
      setLoading(false);
    }
  }, [ownerSessionToken, records.length]);

  useEffect(() => { void loadRecords(); }, [loadRecords]);

  const filtered = useMemo(() => {
    const value = query.trim().toLowerCase();
    if (!value) return records;
    return records.filter((row) =>
      [row.userId, row.userName, row.productId].some((item) => String(item || '').toLowerCase().includes(value))
    );
  }, [records, query]);

  const openHistory = async (row: RechargeRow) => {
    setSelected(row);
    setHistory([]);
    setHistoryError('');
    setHistoryLoading(true);
    try {
      const response = await fetch(apiUrl('/api/owner/recharges/history'), {
        method: 'POST',
        headers: { 'Content-Type': 'application/json', Accept: 'application/json' },
        cache: 'no-store',
        body: JSON.stringify({ token: ownerSessionToken, walletDocumentId: row.walletDocumentId }),
      });
      const data = await response.json().catch(() => ({}));
      if (!response.ok) throw new Error(data?.error || 'Could not load this user’s recharge history.');
      setHistory(Array.isArray(data.recharges) ? data.recharges : []);
    } catch (err: any) {
      setHistoryError(err?.message || 'Could not load recharge history.');
    } finally {
      setHistoryLoading(false);
    }
  };

  return (
    <div className="h-full w-full overflow-y-auto bg-[#f5f6f8] p-3 sm:p-5">
      <div className="mx-auto max-w-[1500px] space-y-4">
        <div className="flex flex-wrap items-center justify-between gap-3">
          <div>
            <h1 className="text-xl font-extrabold text-slate-900">User Recharge</h1>
            <p className="mt-1 text-xs text-slate-500">Verified Google Play recharge receipts from MongoDB.</p>
          </div>
          <button type="button" onClick={() => void loadRecords(true)} disabled={loading}
            className="inline-flex h-9 items-center gap-2 rounded-lg border border-slate-200 bg-white px-3 text-xs font-bold text-slate-700 shadow-sm hover:bg-slate-50 disabled:opacity-60">
            <RefreshCw className={`h-4 w-4 ${loading ? 'animate-spin' : ''}`} /> Refresh
          </button>
        </div>

        <div className="rounded-xl border border-slate-200 bg-white p-3 shadow-sm">
          <div className="flex flex-wrap items-center justify-between gap-3">
            <div className="relative min-w-[220px] flex-1 sm:max-w-sm">
              <Search className="absolute left-3 top-1/2 h-4 w-4 -translate-y-1/2 text-slate-400" />
              <input value={query} onChange={(event) => setQuery(event.target.value)}
                placeholder="Search User ID, name or product"
                className="h-10 w-full rounded-lg border border-slate-200 bg-slate-50 pl-9 pr-3 text-sm text-slate-800 outline-none focus:border-[#197477]" />
            </div>
            <div className="text-xs font-semibold text-slate-500">{format(filtered.length)} recharge orders</div>
          </div>

          {error && <div className="mt-3 rounded-lg border border-red-200 bg-red-50 p-3 text-sm text-red-700">{error}</div>}
          {loading ? (
            <div className="py-14 text-center text-sm text-slate-500">Loading MongoDB recharge records…</div>
          ) : !error && filtered.length === 0 ? (
            <div className="py-14 text-center text-sm text-slate-500">No recharge records found.</div>
          ) : (
            <div className="mt-3 overflow-x-auto">
              <table className="w-full min-w-[980px] border-collapse text-left">
                <thead>
                  <tr className="border-y border-slate-100 bg-slate-50 text-[11px] uppercase tracking-wide text-slate-500">
                    <th className="px-3 py-3 font-bold">User ID</th>
                    <th className="px-3 py-3 font-bold">Rupees ₹</th>
                    <th className="px-3 py-3 font-bold">Coins</th>
                    <th className="px-3 py-3 font-bold">Current Balance</th>
                    <th className="px-3 py-3 font-bold">Current Coins (Before Recharge)</th>
                    <th className="px-3 py-3 font-bold">Order Coins</th>
                    <th className="px-3 py-3 font-bold">Total Coins</th>
                    <th className="px-3 py-3 text-right font-bold">Action</th>
                  </tr>
                </thead>
                <tbody>
                  {filtered.map((row) => (
                    <tr key={row.id} className="border-b border-slate-100 text-xs text-slate-700 hover:bg-slate-50/70">
                      <td className="px-3 py-3">
                        <div className="font-bold text-slate-900">{row.userId || '—'}</div>
                        <div className="mt-0.5 text-[11px] text-slate-400">{row.userName || 'Zyora user'}</div>
                      </td>
                      <td className="px-3 py-3 font-semibold tabular-nums">₹{format(row.rupees)}</td>
                      <td className="px-3 py-3 tabular-nums">{format(row.coins)}</td>
                      <td className="px-3 py-3 font-semibold tabular-nums">{format(row.currentBalance)}</td>
                      <td className="px-3 py-3 font-semibold tabular-nums">{row.preRechargeBalance === null || row.preRechargeBalance === undefined ? '—' : format(row.preRechargeBalance)}</td>
                      <td className="px-3 py-3 tabular-nums">{format(row.orderCoins)}</td>
                      <td className="px-3 py-3 font-bold tabular-nums text-[#197477]">{format(row.totalCoins)}</td>
                      <td className="px-3 py-3 text-right">
                        <button type="button" onClick={() => void openHistory(row)}
                          className="rounded-lg bg-[#197477] px-4 py-2 text-[11px] font-bold text-white hover:bg-[#155f62]">Open</button>
                      </td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
          )}
        </div>
      </div>

      {selected && (
        <div className="fixed inset-0 z-[100] flex items-center justify-center bg-slate-950/50 p-3 sm:p-6" onMouseDown={(event) => { if (event.target === event.currentTarget) setSelected(null); }}>
          <div className="max-h-[90vh] w-full max-w-3xl overflow-hidden rounded-2xl bg-white shadow-2xl">
            <div className="flex items-center justify-between border-b border-slate-100 px-4 py-4 sm:px-6">
              <div>
                <h2 className="text-base font-extrabold text-slate-900">Recharge History</h2>
                <p className="mt-1 text-xs text-slate-500">User ID: <span className="font-bold text-slate-800">{selected.userId}</span></p>
              </div>
              <button type="button" onClick={() => setSelected(null)} className="rounded-full p-2 text-slate-500 hover:bg-slate-100" aria-label="Close"><X className="h-5 w-5" /></button>
            </div>
            <div className="max-h-[calc(90vh-76px)] overflow-y-auto p-4 sm:p-6">
              <div className="mb-4 grid grid-cols-2 gap-3 sm:grid-cols-4">
                <div className="rounded-lg bg-slate-50 p-3"><div className="text-[10px] text-slate-500">Current Balance</div><div className="mt-1 text-sm font-extrabold text-slate-900">{format(selected.currentBalance)}</div></div>
                <div className="rounded-lg bg-slate-50 p-3"><div className="text-[10px] text-slate-500">Recharge Count</div><div className="mt-1 text-sm font-extrabold text-slate-900">{format(history.length)}</div></div>
                <div className="rounded-lg bg-slate-50 p-3"><div className="text-[10px] text-slate-500">Total Coins</div><div className="mt-1 text-sm font-extrabold text-[#197477]">{format(selected.totalCoins)}</div></div>
                <div className="rounded-lg bg-slate-50 p-3"><div className="text-[10px] text-slate-500">Total Paid</div><div className="mt-1 text-sm font-extrabold text-slate-900">₹{format(history.reduce((sum, item) => sum + number(item.rupees), 0))}</div></div>
              </div>
              {historyError && <div className="mb-3 rounded-lg bg-red-50 p-3 text-sm text-red-700">{historyError}</div>}
              {historyLoading ? <div className="py-12 text-center text-sm text-slate-500">Loading user history…</div> : history.length === 0 && !historyError ? (
                <div className="py-12 text-center text-sm text-slate-500">No recharge history for this user.</div>
              ) : (
                <div className="space-y-2">
                  {history.map((item) => (
                    <div key={item.id} className="flex flex-wrap items-center justify-between gap-3 rounded-xl border border-slate-100 p-3">
                      <div className="flex min-w-0 items-start gap-3">
                        <div className="rounded-lg bg-[#197477]/10 p-2 text-[#197477]"><ReceiptText className="h-4 w-4" /></div>
                        <div className="min-w-0">
                          <div className="break-all text-xs font-bold text-slate-900">{item.productId}</div>
                          <div className="mt-1 flex items-center gap-1 text-[11px] text-slate-500"><Clock3 className="h-3 w-3" />{dateTime(item.createdAt)}</div>
                        </div>
                      </div>
                      <div className="text-right">
                        <div className="text-xs font-extrabold text-slate-900">₹{format(item.rupees)}</div>
                        <div className="mt-1 text-[11px] text-slate-500">Coins: {format(item.coins)} · Credited: {format(item.creditedCoins)}</div>
                      </div>
                    </div>
                  ))}
                </div>
              )}
            </div>
          </div>
        </div>
      )}
    </div>
  );
}
