'use client';

import React, { useMemo, useState } from 'react';

type UserLike = {
  id?: string;
  uid?: string;
  appLongId?: string;
  hurryId?: string;
  name?: string;
  username?: string;
  email?: string;
  ipAddress?: string;
  deviceName?: string;
  accountStatus?: string;
  role?: string;
};

const getIp = (user: UserLike) =>
  String(user.ipAddress || '').trim();

const getUserId = (user: UserLike) =>
  String(user.hurryId || user.id || user.uid || user.appLongId || '—');

export default function UserIpSearchTab({ users, loadingUsers }: { users: UserLike[]; loadingUsers: boolean }) {
  const [ipQuery, setIpQuery] = useState('');
  const [searchedIp, setSearchedIp] = useState('');

  const matches = useMemo(() => {
    if (!searchedIp) return [];
    const expected = searchedIp.toLowerCase();
    return users.filter((user) => getIp(user).toLowerCase() === expected);
  }, [users, searchedIp]);

  const search = () => setSearchedIp(ipQuery.trim());

  return (
    <div className="h-full w-full overflow-y-auto bg-[#f5f6f8] p-4 md:p-6">
      <div className="mx-auto max-w-6xl space-y-4">
        <section className="rounded-xl border border-slate-200 bg-white p-4 shadow-sm">
          <h2 className="mb-1 text-lg font-bold text-slate-800">Search Users by IP</h2>
          <p className="mb-4 text-sm text-slate-500">Enter an IP address to find every user account registered with that exact IP.</p>
          <div className="flex flex-col gap-2 sm:flex-row">
            <input
              value={ipQuery}
              onChange={(event) => setIpQuery(event.target.value)}
              onKeyDown={(event) => { if (event.key === 'Enter') search(); }}
              placeholder="Enter user IP address"
              inputMode="decimal"
              className="min-w-0 flex-1 rounded-lg border border-slate-300 px-3 py-3 text-sm outline-none focus:border-[#197477] focus:ring-2 focus:ring-[#197477]/15"
            />
            <button
              type="button"
              onClick={search}
              disabled={!ipQuery.trim() || loadingUsers}
              className="rounded-lg bg-[#197477] px-6 py-3 text-sm font-semibold text-white disabled:cursor-not-allowed disabled:opacity-50"
            >
              Search IP
            </button>
          </div>
          {loadingUsers && <p className="mt-3 text-sm text-slate-500">Loading user records…</p>}
        </section>

        {searchedIp && (
          <section className="overflow-hidden rounded-xl border border-slate-200 bg-white shadow-sm">
            <div className="flex flex-wrap items-center justify-between gap-2 border-b border-slate-100 p-4">
              <div>
                <h3 className="text-sm font-bold text-slate-800">Matching User Accounts</h3>
                <p className="mt-1 break-all text-xs text-slate-500">IP: {searchedIp}</p>
              </div>
              <span className="rounded-full bg-teal-50 px-3 py-1 text-sm font-bold text-[#197477]">{matches.length} users</span>
            </div>
            {loadingUsers ? (
              <p className="p-5 text-sm text-slate-500">Waiting for user records…</p>
            ) : matches.length === 0 ? (
              <p className="p-6 text-center text-sm text-slate-500">No users found for this IP address.</p>
            ) : (
              <div className="overflow-x-auto">
                <table className="w-full min-w-[760px] text-left text-xs">
                  <thead className="bg-slate-50 text-[11px] uppercase text-slate-500">
                    <tr>
                      <th className="px-4 py-3">User ID</th>
                      <th className="px-4 py-3">Name</th>
                      <th className="px-4 py-3">Username</th>
                      <th className="px-4 py-3">Email</th>
                      <th className="px-4 py-3">IP Address</th>
                      <th className="px-4 py-3">Device</th>
                      <th className="px-4 py-3">Status</th>
                    </tr>
                  </thead>
                  <tbody className="divide-y divide-slate-100">
                    {matches.map((user, index) => (
                      <tr key={String(user.uid || user.id || user.appLongId || index)} className="text-slate-700">
                        <td className="px-4 py-3 font-semibold">{getUserId(user)}</td>
                        <td className="px-4 py-3 font-medium">{user.name || 'User'}</td>
                        <td className="px-4 py-3">{user.username || '—'}</td>
                        <td className="px-4 py-3">{user.email || '—'}</td>
                        <td className="px-4 py-3 font-mono">{getIp(user) || '—'}</td>
                        <td className="px-4 py-3">{user.deviceName || '—'}</td>
                        <td className="px-4 py-3">{user.accountStatus || user.role || '—'}</td>
                      </tr>
                    ))}
                  </tbody>
                </table>
              </div>
            )}
          </section>
        )}
      </div>
    </div>
  );
}
