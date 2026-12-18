"use client";

import React, { useState } from "react";
import { apiUrl } from "@/src/lib/api";

export default function DeleteAccountPage() {
  const [accountId, setAccountId] = useState("");
  const [email, setEmail] = useState("");
  const [reason, setReason] = useState("");
  const [confirmed, setConfirmed] = useState(false);
  const [loading, setLoading] = useState(false);
  const [message, setMessage] = useState("");
  const [failed, setFailed] = useState(false);

  const submit = async (event: React.FormEvent) => {
    event.preventDefault();
    if (!confirmed || loading) return;
    setLoading(true); setMessage(""); setFailed(false);
    try {
      const response = await fetch(apiUrl("/api/account-deletion-requests"), {
        method: "POST",
        headers: { "Content-Type": "application/json", Accept: "application/json" },
        cache: "no-store",
        body: JSON.stringify({ accountId: accountId.trim(), email: email.trim(), reason: reason.trim() }),
      });
      const responseText = await response.text();
      let result: any = {};
      try { result = responseText ? JSON.parse(responseText) : {}; } catch { /* Keep a clear fallback for non-JSON server responses. */ }
      if (!response.ok) throw new Error(result.error || `Submission failed (HTTP ${response.status}). Please try again.`);
      if (result.success !== true) throw new Error(result.error || "The server did not confirm your request. Please try again.");
      setMessage("Your account deletion request has been submitted successfully. A 7-day recovery period applies before deletion.");
      setAccountId(""); setEmail(""); setReason(""); setConfirmed(false);
    } catch (error: any) {
      setFailed(true); setMessage(error?.message || "Request could not be submitted.");
    } finally { setLoading(false); }
  };

  return (
    <main className="min-h-screen bg-slate-50 px-4 py-10 text-slate-900">
      <section className="mx-auto max-w-xl rounded-2xl border border-slate-200 bg-white p-6 shadow-sm sm:p-8">
        <p className="text-sm font-bold tracking-wide text-teal-700">ZYORA GROUP VOICE CHAT</p>
        <h1 className="mt-2 text-2xl font-bold">Request Account Deletion</h1>
        <p className="mt-3 text-sm leading-6 text-slate-600">Submit this form to request deletion of your Zyora account. Enter the account ID and email address associated with your account. The Zyora team may contact you to verify the request.</p>
        <form onSubmit={submit} className="mt-6 space-y-4">
          <label className="block text-sm font-semibold">Zyora Account ID
            <input required value={accountId} onChange={e => setAccountId(e.target.value)} maxLength={128} className="mt-1 w-full rounded-lg border border-slate-300 px-3 py-3 text-sm outline-none focus:border-teal-600" placeholder="Enter your account ID" />
          </label>
          <label className="block text-sm font-semibold">Registered email address
            <input required type="email" value={email} onChange={e => setEmail(e.target.value)} maxLength={254} className="mt-1 w-full rounded-lg border border-slate-300 px-3 py-3 text-sm outline-none focus:border-teal-600" placeholder="name@example.com" />
          </label>
          <label className="block text-sm font-semibold">Reason (optional)
            <textarea value={reason} onChange={e => setReason(e.target.value)} maxLength={500} rows={3} className="mt-1 w-full rounded-lg border border-slate-300 px-3 py-3 text-sm outline-none focus:border-teal-600" placeholder="Tell us why you want to delete your account" />
          </label>
          <label className="flex items-start gap-2 text-sm leading-5 text-slate-600">
            <input type="checkbox" checked={confirmed} onChange={e => setConfirmed(e.target.checked)} className="mt-1" />
            I confirm that I am requesting deletion of my Zyora account and understand that account data removal is permanent after the recovery period.
          </label>
          <button disabled={!confirmed || loading} className="w-full rounded-lg bg-red-600 px-4 py-3 text-sm font-bold text-white disabled:cursor-not-allowed disabled:opacity-50">{loading ? "Submitting…" : "Submit deletion request"}</button>
        </form>
        {message && <p role="status" className={`mt-4 rounded-lg p-3 text-sm ${failed ? "bg-red-50 text-red-700" : "bg-emerald-50 text-emerald-800"}`}>{message}</p>}
        <div className="mt-8 border-t border-slate-100 pt-5">
          <h2 className="font-semibold">What happens next?</h2>
          <ul className="mt-2 list-disc space-y-1 pl-5 text-sm leading-6 text-slate-600">
            <li>Your request is received by the Zyora team for review.</li>
            <li>A 7-day recovery period starts when the request is received. You may contact Zyora Support from inside the app during this period to ask to cancel it.</li>
            <li>After the recovery period, an authorized administrator reviews and processes the request.</li>
          </ul>
          <h2 className="mt-5 font-semibold">Data deletion and retention</h2>
          <p className="mt-2 text-sm leading-6 text-slate-600">After the 7-day recovery period and administrator approval, Zyora deletes the matched account profile and login record, profile media, and linked account records for wallet activity, gifts, seller transfers, game activity, check-ins, store inventory, and account bans. Messages or shared room content already delivered to other users may remain in their copies. Records required for legal, security, fraud-prevention, payment-dispute, or service-integrity purposes may be retained for the period required for that purpose. The deletion-request audit record is kept for 30 days after completion and then removed.</p>
          <p className="mt-5 text-xs text-slate-400">Zyora Group Voice Chat · Account deletion request page</p>
        </div>
      </section>
    </main>
  );
}
