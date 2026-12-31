'use client';

import React from 'react';
import { Search } from 'lucide-react';
import { apiUrl } from '@/src/lib/api';

type ManageUsersProps = {
  ownerSessionToken: string;
  users: any[];
  selectedManageUser: any | null;
  setSelectedManageUser: (user: any | null) => void;
  loadingUsers: boolean;
  searchQuery: string;
  handleSearchQueryChange: (event: any) => void;
  selectedUserStatusFilter: 'All' | 'Online' | 'Offline' | 'Banned';
  setSelectedUserStatusFilter: (value: 'All' | 'Online' | 'Offline' | 'Banned') => void;
  selectedRoleFilter: string;
  setSelectedRoleFilter: (value: string) => void;
  setUsersPage: (value: any) => void;
  usersPage: number;
  usersPageSize: number;
  usersPageCount: number;
  paginatedUsers: any[];
  filteredUsers: any[];
  ownerUserImageUrl: (value: any) => string;
};

const USERS_CACHE_STORAGE_KEY = 'manage_users_persistent_cache_v1';
let memoryUsersCache: any[] = [];

const useIsomorphicLayoutEffect =
  typeof window !== 'undefined' ? React.useLayoutEffect : React.useEffect;

const getUserIdentityKeys = (u: any): string[] => {
  const values = [
    u?.uid, u?.firebaseUid, u?.firebaseUID, u?._id, u?.id, u?.appLongId,
    u?.hurryId, u?.accountId, u?.accountNumber, u?.displayAccountNumber,
    u?.displayUserNumber, u?.publicUserId, u?.zyoraId, u?.longId, u?.longID,
    u?.email,
  ];
  return [...new Set(values
    .map((value) => String(value ?? '').trim().toLowerCase())
    .filter(Boolean))];
};

const getUserKey = (u: any): string =>
  getUserIdentityKeys(u)[0] || '';

const mergeUsersIncremental = (prevUsers: any[], incomingUsers: any[]): any[] => {
  const result: any[] = [];
  const identityToIndex = new Map<string, number>();
  for (const user of [...(Array.isArray(prevUsers) ? prevUsers : []), ...(Array.isArray(incomingUsers) ? incomingUsers : [])]) {
    if (!user || typeof user !== 'object') continue;
    const keys = getUserIdentityKeys(user);
    const matchedIndexes = [...new Set(keys
      .map((key) => identityToIndex.get(key))
      .filter((index): index is number => index !== undefined))];
    if (matchedIndexes.length === 0) {
      const index = result.push(user) - 1;
      for (const key of keys) identityToIndex.set(key, index);
      continue;
    }
    const targetIndex = Math.min(...matchedIndexes);
    result[targetIndex] = { ...result[targetIndex], ...user };
    for (const duplicateIndex of matchedIndexes.filter((index) => index !== targetIndex).sort((a, b) => b - a)) {
      result[targetIndex] = { ...result[duplicateIndex], ...result[targetIndex] };
      result.splice(duplicateIndex, 1);
      for (const [key, index] of identityToIndex) {
        if (index === duplicateIndex) identityToIndex.set(key, targetIndex);
        else if (index > duplicateIndex) identityToIndex.set(key, index - 1);
      }
    }
    for (const key of getUserIdentityKeys(result[targetIndex])) identityToIndex.set(key, targetIndex);
  }
  return result;
};

const isSameUserData = (prev: any, next: any): boolean => {
  if (prev === next) return true;
  if (!prev || !next) return false;
  return (
    prev.id === next.id &&
    prev.hurryId === next.hurryId &&
    prev.name === next.name &&
    prev.email === next.email &&
    prev.image === next.image &&
    prev.coins === next.coins &&
    prev.diamonds === next.diamonds &&
    prev.roomsCreated === next.roomsCreated &&
    prev.accountStatus === next.accountStatus &&
    prev.state === next.state &&
    prev.isBlocked === next.isBlocked &&
    prev.isOnline === next.isOnline &&
    prev.online === next.online &&
    prev.onlineStatus === next.onlineStatus &&
    prev.roomId === next.roomId &&
    prev.currentRoomId === next.currentRoomId &&
    prev.role === next.role &&
    prev.position === next.position
  );
};

const readStoredUsers = (): any[] => {
  if (typeof window === 'undefined') return [];
  try {
    const raw = window.localStorage.getItem(USERS_CACHE_STORAGE_KEY);
    if (!raw) return [];
    const parsed = JSON.parse(raw);
    return Array.isArray(parsed) ? parsed : [];
  } catch {
    return [];
  }
};

const writeStoredUsers = (list: any[]) => {
  if (typeof window === 'undefined' || !Array.isArray(list) || list.length === 0) return;
  try {
    window.localStorage.setItem(USERS_CACHE_STORAGE_KEY, JSON.stringify(list));
  } catch {
    // Storage full ya disabled ho toh silently ignore karo
  }
};

type UserTableRowProps = {
  u: any;
  serialNo: number;
  getAvatarUrl: (value: any) => string;
  onOpenUser: (user: any) => void;
};

const UserTableRow = React.memo(
  function UserTableRow({ u, serialNo, getAvatarUrl, onOpenUser }: UserTableRowProps) {
    const userData = u as any;
    const isOnline = Boolean(
      userData.isOnline ||
        userData.online ||
        userData.onlineStatus ||
        userData.roomId ||
        userData.currentRoomId
    );
    void isOnline;
    const userState = String(
      userData.accountStatus || userData.state || (userData.isBlocked ? 'Blocked' : 'Active')
    );
    const coins = Number(userData.coins ?? 0);
    const diamonds = Number(userData.diamonds ?? 0);
    const roomsCreated = Number(userData.roomsCreated ?? 0);

    return (
      <tr className="hover:bg-slate-50/70 transition-colors">
        <td className="py-3 pl-4 pr-2 text-xs text-slate-500 tabular-nums">{serialNo}</td>
        <td className="py-3 px-2">
          <div className="flex items-center gap-2.5 min-w-0">
            {u.image ? (
              <div className="w-9 h-9 rounded-full overflow-hidden border border-slate-200 shrink-0 bg-slate-50">
                <img
                  src={getAvatarUrl(u.image)}
                  alt={u.name}
                  className="w-full h-full object-cover"
                  onError={(e) => {
                    (e.target as HTMLImageElement).style.display = 'none';
                    const parent = (e.target as HTMLImageElement).parentElement;
                    if (parent && !parent.querySelector('.avatar-fallback')) {
                      const div = document.createElement('div');
                      div.className =
                        'avatar-fallback w-full h-full bg-slate-100 text-slate-600 font-semibold flex items-center justify-center text-sm';
                      div.textContent = u.name.charAt(0).toUpperCase();
                      parent.appendChild(div);
                    }
                  }}
                />
              </div>
            ) : (
              <div className="w-9 h-9 rounded-full bg-slate-100 text-slate-600 flex items-center justify-center font-semibold text-sm shrink-0">
                {u.name.charAt(0).toUpperCase()}
              </div>
            )}
            <div className="flex flex-col min-w-0">
              <span className="text-xs font-medium text-slate-800 truncate max-w-[150px]">{u.name}</span>
            </div>
          </div>
        </td>
        <td className="py-3 px-2 text-xs text-slate-600 tabular-nums">{u.hurryId || u.id || '—'}</td>
        <td className="py-3 px-2 text-xs text-slate-600">
          <span className="block max-w-[220px] truncate" title={u.email || ''}>
            {u.email && u.email !== '—' ? u.email : '—'}
          </span>
        </td>
        <td className="py-3 px-2">
          <span
            className={`inline-flex px-2 py-1 rounded-full text-[10px] font-medium ${
              /active/i.test(userState)
                ? 'bg-emerald-50 text-emerald-700'
                : 'bg-slate-100 text-slate-600'
            }`}
          >
            {userState}
          </span>
        </td>
        <td className="py-3 px-2 text-xs text-slate-600 tabular-nums">
          {Number(coins || 0).toLocaleString()}
        </td>
        <td className="py-3 px-2 text-xs text-slate-600 tabular-nums">
          {Number(diamonds || 0).toLocaleString()}
        </td>
        <td className="py-3 px-2 text-xs text-slate-600 tabular-nums">{roomsCreated}</td>
        <td className="py-3 pr-4 text-right">
          <button
            type="button"
            onClick={() => onOpenUser(userData)}
            className="px-3 py-1.5 rounded-md bg-[#197477] hover:bg-[#17696c] text-white text-[10px] font-semibold transition-colors"
          >
            Open
          </button>
        </td>
      </tr>
    );
  },
  (prevProps, nextProps) =>
    prevProps.serialNo === nextProps.serialNo && isSameUserData(prevProps.u, nextProps.u)
);

function ManageUsers({
  ownerSessionToken, users, selectedManageUser, setSelectedManageUser, loadingUsers,
  searchQuery, handleSearchQueryChange, selectedUserStatusFilter,
  setSelectedUserStatusFilter, selectedRoleFilter, setSelectedRoleFilter,
  setUsersPage, usersPage, usersPageSize, usersPageCount,
  paginatedUsers, filteredUsers, ownerUserImageUrl
}: ManageUsersProps) {
  const [giftHistory] = React.useState<any[]>([]);
  const [giftHistoryLoading] = React.useState(false);

  // Tab switch par turant memory cache se uthayega, zero blank/reload
  const [cachedUsers, setCachedUsers] = React.useState<any[]>(() => {
    if (memoryUsersCache.length > 0) {
      return users.length > 0 ? mergeUsersIncremental(memoryUsersCache, users) : memoryUsersCache;
    }
    return users;
  });

  // Page refresh par paint hone se pehle localStorage se restore karega
  useIsomorphicLayoutEffect(() => {
    if (cachedUsers.length === 0) {
      const stored = readStoredUsers();
      if (stored.length > 0) {
        memoryUsersCache = stored;
        setCachedUsers(stored);
      }
    }
  }, []);

  // Jab bhi naya data aaye, purana data wipe kiye bina + merge karo
  React.useEffect(() => {
    if (!Array.isArray(users) || users.length === 0) return;

    setCachedUsers((prev) => {
      const base = prev.length > 0 ? prev : memoryUsersCache;
      const merged = mergeUsersIncremental(base, users);
      memoryUsersCache = merged;
      writeStoredUsers(merged);
      return merged;
    });
  }, [users]);

  const setSelectedManageUserRef = React.useRef(setSelectedManageUser);
  setSelectedManageUserRef.current = setSelectedManageUser;
  const handleOpenUser = React.useCallback((user: any) => {
    setSelectedManageUserRef.current(user);
  }, []);

  const ownerUserImageUrlRef = React.useRef(ownerUserImageUrl);
  ownerUserImageUrlRef.current = ownerUserImageUrl;
  const getAvatarUrl = React.useCallback((value: any) => {
    return ownerUserImageUrlRef.current(value);
  }, []);

  const stableUsers = React.useMemo(() => mergeUsersIncremental([], cachedUsers.length > 0 ? cachedUsers : users), [cachedUsers, users]);

  const stableUserMap = React.useMemo(() => {
    const map = new Map<string, any>();
    for (const u of stableUsers) {
      const key = getUserKey(u);
      if (key) map.set(key, u);
    }
    return map;
  }, [stableUsers]);

  // Agar refresh/tab switch ke time parent users [] bhej de, toh cachedUsers par hi filter/pagination chala do
  const effectiveFilteredUsers = React.useMemo(() => {
    if (users.length > 0) {
      return mergeUsersIncremental([], filteredUsers).map((u) => {
        const key = getUserKey(u);
        return (key && stableUserMap.get(key)) || u;
      });
    }

    if (stableUsers.length === 0) return [];

    const query = String(searchQuery || '').trim().toLowerCase();
    return stableUsers.filter((u) => {
      const isOnline = Boolean(
        u?.isOnline || u?.online || u?.onlineStatus || u?.roomId || u?.currentRoomId
      );
      const isBanned = Boolean(
        u?.isBlocked || /ban|block/i.test(String(u?.accountStatus || u?.state || ''))
      );

      if (selectedUserStatusFilter === 'Online' && !isOnline) return false;
      if (selectedUserStatusFilter === 'Offline' && isOnline) return false;
      if (selectedUserStatusFilter === 'Banned' && !isBanned) return false;

      if (selectedRoleFilter && selectedRoleFilter !== 'All Roles') {
        const role = String(u?.role || u?.position || 'NORMAL').toUpperCase();
        if (role !== selectedRoleFilter.toUpperCase()) return false;
      }

      if (query) {
        const haystack = [
          u?.name, u?.username, u?.email, u?.hurryId, u?.accountId,
          u?.accountNumber, u?.displayAccountNumber, u?.displayUserNumber,
          u?.publicUserId, u?.zyoraId, u?.id, u?._id, u?.uid,
          u?.firebaseUid, u?.firebaseUID, u?.appLongId, u?.longId, u?.longID
        ].filter(Boolean).join(' ').toLowerCase();
        if (!haystack.includes(query)) return false;
      }

      return true;
    });
  }, [
    users.length,
    filteredUsers,
    stableUserMap,
    stableUsers,
    searchQuery,
    selectedUserStatusFilter,
    selectedRoleFilter,
  ]);

  const effectivePageCount = React.useMemo(() => {
    if (users.length > 0) return usersPageCount;
    return Math.max(1, Math.ceil(effectiveFilteredUsers.length / Math.max(1, usersPageSize)));
  }, [users.length, usersPageCount, effectiveFilteredUsers.length, usersPageSize]);

  const effectivePaginatedUsers = React.useMemo(() => {
    if (users.length > 0) {
      return mergeUsersIncremental([], paginatedUsers).map((u) => {
        const key = getUserKey(u);
        return (key && stableUserMap.get(key)) || u;
      });
    }
    const start = (usersPage - 1) * usersPageSize;
    return effectiveFilteredUsers.slice(start, start + usersPageSize);
  }, [users.length, paginatedUsers, stableUserMap, effectiveFilteredUsers, usersPage, usersPageSize]);

  // Sirf tabhi loading dikhao jab sach me koi cached user hi na ho
  const showInitialLoading = loadingUsers && stableUsers.length === 0;

  return (
    <>
        {!selectedManageUser && (
          <div className="flex flex-col h-full bg-[#f5f6f8]">
            <div className="px-6 py-5 border-b border-slate-200 bg-white shadow-sm">
              <div className="flex items-center justify-between gap-4">
                <h2 className="text-xl font-bold text-slate-800">Users</h2>
                <span className="text-xs font-semibold px-3 py-1 bg-slate-100 text-slate-600 rounded-full">Total Users: {stableUsers.length.toLocaleString()}</span>
              </div>
              <div className="mt-5 flex flex-nowrap items-center gap-3 overflow-x-auto">
                <div className="relative w-[140px] md:w-[220px] shrink-0">
                  <Search className="w-4 h-4 text-slate-400 absolute left-3.5 top-3" />
                  <input
                    type="text"
                    value={searchQuery}
                    onChange={handleSearchQueryChange}
                    placeholder="Search by ID or name..."
                    className="w-full pl-10 pr-4 py-2.5 bg-slate-50 border border-slate-200 rounded-lg text-sm focus:outline-none focus:border-blue-400 font-medium text-slate-900 placeholder:text-slate-400 caret-slate-900"
                  />
                </div>
                <div className="flex flex-nowrap items-center gap-2 shrink-0">
                  {(['All', 'Online', 'Offline', 'Banned'] as const).map((filter) => (
                    <button
                      key={filter}
                      type="button"
                      onClick={() => { setSelectedUserStatusFilter(filter); setUsersPage(1); }}
                      className={`px-4 py-2 rounded-lg text-xs font-bold transition-colors ${selectedUserStatusFilter === filter ? 'bg-[#197477] text-white' : 'bg-slate-100 text-slate-600 hover:bg-slate-200'}`}
                    >
                      {filter}
                    </button>
                  ))}
                  <select
                    value={selectedRoleFilter}
                    onChange={(e) => { setSelectedRoleFilter(e.target.value); setUsersPage(1); }}
                    aria-label="Filter by role"
                    className="px-3 py-2 bg-white border border-slate-200 rounded-lg text-xs font-semibold text-slate-700 outline-none hover:bg-slate-50 cursor-pointer"
                  >
                    <option value="All Roles">Filter</option>
                    <option>NORMAL</option>
                    <option>HOST</option>
                    <option>AGENCY</option>
                    <option>ADMIN</option>
                  </select>
                  <span className="px-3 py-2 rounded-lg bg-slate-50 border border-slate-200 text-xs font-bold text-slate-600">A–Z</span>
                </div>
              </div>
            </div>

            <div className="p-5 md:p-6 flex-1 overflow-y-auto">

              {showInitialLoading && (
                <div className="mb-3 rounded-lg border border-blue-100 bg-blue-50 px-4 py-2 text-xs font-medium text-blue-700">
                  Loading users… Existing users remain visible while new records are syncing.
                </div>
              )}
              <div className="w-full overflow-x-auto rounded-xl border border-slate-200 bg-white shadow-sm">
                  <table className="w-full text-left border-collapse min-w-[920px]">
                    <thead>
                      <tr className="border-b border-slate-100 text-[10px] font-semibold text-slate-500 uppercase tracking-wide">
                        <th className="py-3 pl-4 pr-2 w-14">S.No</th>
                        <th className="py-3 px-2">User</th>
                        <th className="py-3 px-2">ID Number</th>
                        <th className="py-3 px-2">Gmail</th>
                        <th className="py-3 px-2">State</th>
                        <th className="py-3 px-2">Coins</th>
                        <th className="py-3 px-2">Diamond</th>
                        <th className="py-3 px-2">Rooms</th>
                        <th className="py-3 pr-4 text-right">Action</th>
                      </tr>
                    </thead>
                    <tbody className="divide-y divide-slate-100">
                      {effectivePaginatedUsers.map((u, idx) => (
                        <UserTableRow
                          key={getUserKey(u) || idx}
                          u={u}
                          serialNo={(usersPage - 1) * usersPageSize + idx + 1}
                          getAvatarUrl={getAvatarUrl}
                          onOpenUser={handleOpenUser}
                        />
                      ))}
                      {!showInitialLoading && effectiveFilteredUsers.length === 0 && (
                        <tr>
                          <td colSpan={9} className="py-8 text-center text-slate-400 font-medium text-sm">
                            No users found matching query
                          </td>
                        </tr>
                      )}
                    </tbody>
                  </table>
              </div>
              {effectiveFilteredUsers.length > 0 && (
                <div className="mt-5 flex items-center justify-between border-t border-slate-100 pt-4">
                  <span className="text-xs font-medium text-slate-500">
                    Showing {(usersPage - 1) * usersPageSize + 1}–{Math.min(usersPage * usersPageSize, effectiveFilteredUsers.length)} of {effectiveFilteredUsers.length} users
                  </span>
                  <div className="flex items-center gap-2">
                    <button type="button" disabled={usersPage <= 1} onClick={() => setUsersPage((page: number) => Math.max(1, page - 1))} className="rounded-lg border border-slate-200 px-3 py-2 text-xs font-semibold text-slate-600 disabled:cursor-not-allowed disabled:opacity-40">Previous</button>
                    <span className="min-w-[74px] text-center text-xs font-semibold text-slate-600">Page {usersPage} of {effectivePageCount}</span>
                    <button type="button" disabled={usersPage >= effectivePageCount} onClick={() => setUsersPage((page: number) => Math.min(effectivePageCount, page + 1))} className="rounded-lg border border-slate-200 px-3 py-2 text-xs font-semibold text-slate-600 disabled:cursor-not-allowed disabled:opacity-40">Next</button>
                  </div>
                </div>
              )}
            </div>
          </div>
        )}

        {selectedManageUser && (
          <div className="flex-1 min-h-0 overflow-y-auto bg-[#f5f6fa] p-4 md:p-6">
            <div className="mx-auto max-w-5xl space-y-4">
              <div className="flex items-center justify-between gap-3">
                <div>
                  <h2 className="text-xl font-bold text-slate-800">User</h2>
                  <p className="text-xs text-slate-400">User Details</p>
                </div>
                <button type="button" onClick={() => setSelectedManageUser(null)} className="rounded-md bg-[#197477] px-4 py-2 text-xs font-semibold text-white hover:bg-[#17696c]">Back to Users</button>
              </div>

              <section className="rounded-md border border-slate-200 bg-white p-4 shadow-sm">
                <h3 className="mb-3 text-sm font-semibold text-slate-800">User Details</h3>
                <div className="grid grid-cols-1 gap-3 sm:grid-cols-2 lg:grid-cols-4">
                  {[
                    ["Name", selectedManageUser.name || ""],
                    ["Username", selectedManageUser.username || ""],
                    ["Country", selectedManageUser.country || ""],
                    ["Birthday", selectedManageUser.birthday || selectedManageUser.birthDate || ""],
                    ["Comment", selectedManageUser.comment || ""],
                    ["Avatar", selectedManageUser.image || ""],
                    ["Gender", selectedManageUser.gender ?? selectedManageUser.genderType ?? selectedManageUser.sex ?? "—"],
                    ["Position", selectedManageUser.position || selectedManageUser.role || "User"],
                    ["State", selectedManageUser.accountStatus || selectedManageUser.state || "Active"]
                  ].map(([label, value]) => (
                    <label key={label} className="block min-w-0 text-[11px] font-medium text-slate-600">
                      <span className="mb-1 block">{label}</span>
                      <input readOnly value={String(value ?? "")} className="w-full rounded border border-slate-200 bg-white px-2.5 py-2 text-xs text-slate-700 outline-none" />
                    </label>
                  ))}
                </div>
              </section>

              <section className="rounded-md border border-slate-200 bg-white p-4 shadow-sm">
                <h3 className="mb-3 text-sm font-semibold text-slate-800">Controls</h3>
                <div className="space-y-3">
                  <div className="grid grid-cols-1 gap-3 sm:grid-cols-2">
                    <label className="block text-[11px] font-medium text-slate-600">Coins<input readOnly value={Number(selectedManageUser.coins ?? selectedManageUser.coin ?? selectedManageUser.walletCoins ?? selectedManageUser.balance ?? selectedManageUser.wallet?.coins ?? selectedManageUser.wallet?.coin ?? 0).toLocaleString("en-IN")} className="mt-1 w-full rounded border border-slate-200 bg-slate-50 px-2.5 py-2 text-xs text-slate-700" /></label>
                    <label className="block text-[11px] font-medium text-slate-600">Diamonds<input readOnly value={Number(selectedManageUser.diamonds ?? selectedManageUser.diamond ?? selectedManageUser.walletDiamonds ?? selectedManageUser.wallet?.diamonds ?? selectedManageUser.wallet?.diamond ?? 0).toLocaleString("en-IN")} className="mt-1 w-full rounded border border-slate-200 bg-slate-50 px-2.5 py-2 text-xs text-slate-700" /></label>
                  </div>
                  <label className="block text-[11px] font-medium text-slate-600">Coins delta · Current: {Number(selectedManageUser.coins ?? selectedManageUser.coin ?? selectedManageUser.walletCoins ?? selectedManageUser.balance ?? selectedManageUser.wallet?.coins ?? selectedManageUser.wallet?.coin ?? 0).toLocaleString("en-IN")}<input type="number" defaultValue="0" className="mt-1 w-full rounded border border-slate-200 px-2.5 py-2 text-xs text-slate-700" /></label>
                  <label className="block text-[11px] font-medium text-slate-600">Diamond delta · Current: {Number(selectedManageUser.diamonds ?? selectedManageUser.diamond ?? selectedManageUser.walletDiamonds ?? selectedManageUser.wallet?.diamonds ?? selectedManageUser.wallet?.diamond ?? 0).toLocaleString("en-IN")}<input type="number" defaultValue="0" className="mt-1 w-full rounded border border-slate-200 px-2.5 py-2 text-xs text-slate-700" /></label>
                  <label className="block text-[11px] font-medium text-slate-600">Note<input defaultValue="admin adjustment" className="mt-1 w-full rounded border border-slate-200 px-2.5 py-2 text-xs text-slate-700" /></label>
                  <button type="button" disabled title="Balance adjustment API is not connected" className="w-full rounded bg-[#197477] px-3 py-2 text-xs font-semibold text-white opacity-60">Adjust balance</button>
                  <label className="block text-[11px] font-medium text-slate-600">VIP plan<select defaultValue="VIP 1 - 30 days" className="mt-1 w-full rounded border border-slate-200 bg-white px-2.5 py-2 text-xs text-slate-700"><option>VIP 1 - 30 days</option><option>VIP 2 - 30 days</option><option>VIP 3 - 30 days</option></select></label>
                  <label className="block text-[11px] font-medium text-slate-600">Days override<input type="number" min="1" className="mt-1 w-full rounded border border-slate-200 px-2.5 py-2 text-xs text-slate-700" /></label>
                  <button type="button" disabled title="VIP grant API is not connected" className="w-full rounded bg-[#197477] px-3 py-2 text-xs font-semibold text-white opacity-60">Grant VIP</button>
                  <button type="button" disabled title="VIP cancellation API is not connected" className="rounded bg-[#197477] px-3 py-2 text-xs font-semibold text-white opacity-60">Cancel active VIP</button>
                </div>
              </section>

              {(["VIP History", "Wallet Activity"] as const).map((heading) => (
                <section key={heading} className="rounded-md border border-slate-200 bg-white p-4 shadow-sm">
                  <h3 className="mb-3 text-sm font-semibold text-slate-800">{heading}</h3>
                  <p className="py-2 text-[11px] text-slate-400">No records loaded.</p>
                </section>
              ))}
              <section className="rounded-md border border-slate-200 bg-white p-4 shadow-sm">
                <h3 className="mb-3 text-sm font-semibold text-slate-800">Gift Collection History</h3>
                {giftHistoryLoading && giftHistory.length === 0 ? (
                  <p className="py-2 text-[11px] text-slate-400">Loading saved gift history…</p>
                ) : giftHistory.length ? (
                  <div className="overflow-x-auto">
                    <table className="w-full min-w-[620px] text-left text-xs">
                      <thead><tr className="border-b text-slate-400"><th className="py-2 pr-3">Gift</th><th className="py-2 pr-3">Count</th><th className="py-2 pr-3">Diamonds</th><th className="py-2 pr-3">Room</th><th className="py-2">Updated</th></tr></thead>
                      <tbody className="divide-y divide-slate-100">
                        {giftHistory.map((item: any, index: number) => (
                          <tr key={String(item.id || item._id || index)}>
                            <td className="py-2 pr-3 font-medium text-slate-700">{item.giftName || item.name || 'Gift'}{item.giftImage ? <img src={item.giftImage} alt="" className="ml-2 inline-block h-7 w-7 rounded object-contain" /> : null}</td>
                            <td className="py-2 pr-3 text-slate-600">{Number(item.count || 0).toLocaleString('en-IN')}</td>
                            <td className="py-2 pr-3 text-slate-600">{Number(item.diamondAmount || item.amount || 0).toLocaleString('en-IN')}</td>
                            <td className="py-2 pr-3 text-slate-600">{item.roomId || '—'}</td>
                            <td className="py-2 text-slate-500">{item.updatedAt || item.timestamp ? new Date(Number(item.updatedAt || item.timestamp)).toLocaleString() : '—'}</td>
                          </tr>
                        ))}
                      </tbody>
                    </table>
                  </div>
                ) : <p className="py-2 text-[11px] text-slate-400">No saved gift collection records.</p>}
              </section>
            </div>
          </div>
        )}
    </>
  );
}

export default React.memo(ManageUsers);
