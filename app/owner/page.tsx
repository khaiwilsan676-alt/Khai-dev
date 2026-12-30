'use client';

import React, { useState, useEffect } from 'react';
import { ChevronDown } from 'lucide-react';
import { auth } from '@/src/lib/firebase';
import { onAuthStateChanged } from 'firebase/auth';
import {
  ROOM_API_BASE,
  ownerUserImageValue,
  ownerUserImageUrl,
  loadAllFeedbacksFromIndexedDB,
  saveFeedbackToIndexedDB,
  loadAllSupportChatsFromIndexedDB,
  saveSupportChatToIndexedDB,
  loadOwnerPrivateMessagesFromIndexedDB,
  saveOwnerPrivateMessagesToIndexedDB,
  loadLuckyBagHistory,
  saveLuckyBagHistory,
  OWNER_SHARED_DB_STORES,
  readOwnerSharedStore,
  writeOwnerSharedStore,
  UserRecord,
} from '@/components/owner/ownerShared';

import Reports from '@/components/Reports';
import Dashboard from '@/components/owner/Dashboard';
import OwnerBan from '@/components/ownerban';
import ManageRooms from '@/components/owner/ManageRooms';
import ManageUsers from '@/components/owner/ManageUsers';
import UserDetailTab from '@/components/owner/UserDetailTab';
import UserIpSearchTab from '@/components/owner/UserIpSearchTab';
import SellerCenterUsers from '@/components/owner/SellerCenterUsers';
import OwnerAssetsPanel from '@/components/owner/OwnerAssetsPanel';
import GameManagementTab from '@/components/owner/GameManagementTab';
import ThemesTab from '@/components/owner/ThemesTab';
import MasterWalletTab from '@/components/owner/MasterWalletTab';
import UserRechargeTab from '@/components/owner/UserRechargeTab';
import FeedbackTab from '@/components/owner/FeedbackTab';
import AccountDeletionsTab from '@/components/owner/AccountDeletionsTab';
import OfficialMsgTab from '@/components/owner/OfficialMsgTab';
import DiscoverPostsTab from '@/components/owner/DiscoverPostsTab';
import BannerTab from '@/components/owner/BannerTab';
import AnalysisTab from '@/components/owner/AnalysisTab';
import OwnerUserModals from '@/components/owner/OwnerUserModals';
import { apiUrl } from '@/src/lib/api';
import socket from '@/src/lib/socket';

// SIDEBAR ACCORDION COMPONENT
// ==============================================================
const SidebarCategory = ({ icon, title, items, activeItem, setActiveItem, setIsSidebarOpen }: any) => {
  const hasActiveChild = items.some((item: any) => item.id === activeItem);
  const [isExpanded, setIsExpanded] = useState(hasActiveChild);

  return (
    <div className="mb-2">
      <div
        onClick={() => setIsExpanded(!isExpanded)}
        className="flex items-center gap-3 px-6 py-2 text-[14px] font-bold text-white hover:bg-white/5 cursor-pointer transition-colors"
      >
        <span className="text-[16px] drop-shadow-md">{icon}</span>
        <span>{title}</span>
        <ChevronDown className={`w-4 h-4 ml-auto opacity-70 transition-transform duration-200 ${isExpanded ? 'rotate-180' : ''}`} />
      </div>

      {isExpanded && (
        <div className="flex flex-col mt-1">
          {items.map((item: any) => (
            <button
              key={item.id}
              onClick={() => {
                setActiveItem(item.id);
              }}
              className={`flex items-center gap-3 px-6 py-2.5 pl-[52px] text-[13px] font-bold transition-colors w-full text-left
                ${
                  activeItem === item.id
                    ? 'text-white bg-[#197477]/25 border-l-[3px] border-[#42b8ae]'
                    : 'text-gray-300 hover:text-white hover:bg-white/5 border-l-[3px] border-transparent'
                }
              `}
            >
              <span className="text-[14px] drop-shadow-sm">{item.icon}</span>
              {item.label}
            </button>
          ))}
        </div>
      )}
    </div>
  );
};

// ==============================================================
// LOGIN FORM COMPONENT
// ==============================================================
const LoginForm = ({ onLoginSuccess }: { onLoginSuccess: (token: string) => void }) => {
  const [email, setEmail] = useState('');
  const [password, setPassword] = useState('');
  const [error, setError] = useState('');
  const [loading, setLoading] = useState(false);
  const [language, setLanguage] = useState('English');

  const translations: Record<
    string,
    { language: string; email: string; password: string; login: string; loggingIn: string; invalid: string; failed: string }
  > = {
    English: {
      language: 'Language',
      email: 'Email',
      password: 'Password',
      login: 'Login',
      loggingIn: 'Logging in...',
      invalid: 'Invalid email or password.',
      failed: 'Login failed. Please try again.',
    },
    Hindi: {
      language: 'भाषा',
      email: 'ईमेल',
      password: 'पासवर्ड',
      login: 'लॉगिन',
      loggingIn: 'लॉगिन हो रहा है...',
      invalid: 'ईमेल या पासवर्ड गलत है।',
      failed: 'लॉगिन विफल। दोबारा कोशिश करें।',
    },
    Bengali: {
      language: 'ভাষা',
      email: 'ইমেইল',
      password: 'পাসওয়ার্ড',
      login: 'লগইন',
      loggingIn: 'লগইন হচ্ছে...',
      invalid: 'ভুল ইমেইল বা পাসওয়ার্ড।',
      failed: 'লগইন ব্যর্থ হয়েছে। আবার চেষ্টা করুন।',
    },
    Urdu: {
      language: 'زبان',
      email: 'ای میل',
      password: 'پاس ورڈ',
      login: 'لاگ اِن',
      loggingIn: 'لاگ اِن ہو رہا ہے...',
      invalid: 'ای میل یا پاس ورڈ غلط ہے۔',
      failed: 'لاگ اِن ناکام۔ دوبارہ کوشش کریں۔',
    },
    Arabic: {
      language: 'اللغة',
      email: 'البريد الإلكتروني',
      password: 'كلمة المرور',
      login: 'تسجيل الدخول',
      loggingIn: 'جارٍ تسجيل الدخول...',
      invalid: 'البريد الإلكتروني أو كلمة المرور غير صحيحة.',
      failed: 'فشل تسجيل الدخول. حاول مرة أخرى.',
    },
    Spanish: {
      language: 'Idioma',
      email: 'Correo electrónico',
      password: 'Contraseña',
      login: 'Iniciar sesión',
      loggingIn: 'Iniciando sesión...',
      invalid: 'Correo o contraseña incorrectos.',
      failed: 'No se pudo iniciar sesión. Inténtalo de nuevo.',
    },
    French: {
      language: 'Langue',
      email: 'E-mail',
      password: 'Mot de passe',
      login: 'Connexion',
      loggingIn: 'Connexion...',
      invalid: 'E-mail ou mot de passe incorrect.',
      failed: 'Échec de connexion. Réessayez.',
    },
    Portuguese: {
      language: 'Idioma',
      email: 'E-mail',
      password: 'Senha',
      login: 'Entrar',
      loggingIn: 'Entrando...',
      invalid: 'E-mail ou senha inválidos.',
      failed: 'Falha no login. Tente novamente.',
    },
    Indonesian: {
      language: 'Bahasa',
      email: 'Email',
      password: 'Kata sandi',
      login: 'Masuk',
      loggingIn: 'Sedang masuk...',
      invalid: 'Email atau kata sandi salah.',
      failed: 'Gagal masuk. Silakan coba lagi.',
    },
    Turkish: {
      language: 'Dil',
      email: 'E-posta',
      password: 'Şifre',
      login: 'Giriş yap',
      loggingIn: 'Giriş yapılıyor...',
      invalid: 'E-posta veya şifre hatalı.',
      failed: 'Giriş başarısız. Tekrar deneyin.',
    },
    Russian: {
      language: 'Язык',
      email: 'Электронная почта',
      password: 'Пароль',
      login: 'Войти',
      loggingIn: 'Вход...',
      invalid: 'Неверная почта или пароль.',
      failed: 'Не удалось войти. Попробуйте ещё раз.',
    },
    Chinese: {
      language: '语言',
      email: '电子邮箱',
      password: '密码',
      login: '登录',
      loggingIn: '正在登录...',
      invalid: '邮箱或密码错误。',
      failed: '登录失败，请重试。',
    },
    Japanese: {
      language: '言語',
      email: 'メールアドレス',
      password: 'パスワード',
      login: 'ログイン',
      loggingIn: 'ログイン中...',
      invalid: 'メールアドレスまたはパスワードが違います。',
      failed: 'ログインに失敗しました。もう一度お試しください。',
    },
    Korean: {
      language: '언어',
      email: '이메일',
      password: '비밀번호',
      login: '로그인',
      loggingIn: '로그인 중...',
      invalid: '이메일 또는 비밀번호가 올바르지 않습니다.',
      failed: '로그인에 실패했습니다. 다시 시도하세요.',
    },
  };
  const t = translations[language] || translations.English;
  const isRtl = language === 'Urdu' || language === 'Arabic';

  const handleSubmit = async (e: React.FormEvent) => {
    e.preventDefault();
    if (loading) return;
    setLoading(true);
    setError('');
    try {
      const response = await fetch(apiUrl('/api/owner/login'), {
        method: 'POST',
        headers: { 'Content-Type': 'application/json', Accept: 'application/json' },
        cache: 'no-store',
        body: JSON.stringify({ email: email.trim(), password }),
      });
      const result = await response.json().catch(() => ({}));
      if (!response.ok || !result?.token) {
        throw new Error(result?.error || t.invalid);
      }
      onLoginSuccess(String(result.token));
    } catch (err: any) {
      setError(err?.message || t.failed);
    } finally {
      setLoading(false);
    }
  };

  return (
    <div dir={isRtl ? 'rtl' : 'ltr'} className="min-h-screen w-full flex items-center justify-center bg-[#f4f6fb] p-4 relative">
      <div className="absolute top-3 right-3 flex flex-col items-start gap-1">
        <label htmlFor="owner-login-language" className="text-[9px] text-slate-500">
          {t.language}
        </label>
        <select
          id="owner-login-language"
          value={language}
          onChange={(e) => setLanguage(e.target.value)}
          className="h-7 min-w-[112px] px-2 bg-white border border-[#9bbfc0] rounded text-[10px] text-slate-600 outline-none"
        >
          <option value="English">English</option>
          <option value="Hindi">हिन्दी</option>
          <option value="Bengali">বাংলা</option>
          <option value="Urdu">اردو</option>
          <option value="Arabic">العربية</option>
          <option value="Spanish">Español</option>
          <option value="French">Français</option>
          <option value="Portuguese">Português</option>
          <option value="Indonesian">Bahasa Indonesia</option>
          <option value="Turkish">Türkçe</option>
          <option value="Russian">Русский</option>
          <option value="Chinese">中文</option>
          <option value="Japanese">日本語</option>
          <option value="Korean">한국어</option>
        </select>
      </div>
      <div className="w-full max-w-[290px] bg-white rounded-md border border-slate-200 shadow-sm p-4">
        <h1 className="text-[16px] font-semibold text-slate-800 mb-3">Zyora App</h1>
        <form onSubmit={handleSubmit} className="space-y-3">
          <div>
            <label className="block text-[10px] font-medium text-slate-600 mb-1">{t.email}</label>
            <input
              type="email"
              autoComplete="username"
              required
              value={email}
              onChange={(e) => setEmail(e.target.value)}
              placeholder={t.email}
              className="w-full h-7 px-2 bg-white border border-slate-200 rounded text-[12px] text-slate-900 placeholder:text-slate-400 focus:outline-none focus:border-[#197477]"
            />
          </div>
          <div>
            <label className="block text-[10px] font-medium text-slate-600 mb-1">{t.password}</label>
            <input
              type="password"
              autoComplete="current-password"
              required
              value={password}
              onChange={(e) => setPassword(e.target.value)}
              placeholder={t.password}
              className="w-full h-7 px-2 bg-white border border-slate-200 rounded text-[12px] text-slate-900 placeholder:text-slate-400 focus:outline-none focus:border-[#197477]"
            />
          </div>
          {error && <div className="text-[10px] font-medium text-red-600">{error}</div>}
          <button
            type="submit"
            disabled={loading}
            className="w-full h-7 bg-[#197477] hover:bg-[#17696c] disabled:opacity-70 text-white text-[11px] font-semibold rounded"
          >
            {loading ? t.loggingIn : t.login}
          </button>
        </form>
      </div>
    </div>
  );
};

// ==============================================================
// MAIN PAGE
// ==============================================================
export default function StaffPanel() {
  const [isLoggedIn, setIsLoggedIn] = useState(false);
  const [authChecked, setAuthChecked] = useState(false);
  const [ownerSessionToken, setOwnerSessionToken] = useState('');

  useEffect(() => {
    let active = true;
    const verifySavedSession = async () => {
      const saved = typeof window !== 'undefined' ? localStorage.getItem('zyora_owner_panel_session_v2') : null;
      if (!saved) {
        if (active) setAuthChecked(true);
        return;
      }
      // Restore the dashboard immediately from the saved owner session.
      // Verify the token in the background so reopening the panel does not
      // replace the entire dashboard with a blocking spinner.
      if (active) {
        setOwnerSessionToken(saved);
        setIsLoggedIn(true);
        setAuthChecked(true);
      }
      try {
        const response = await fetch(apiUrl('/api/owner/verify'), {
          method: 'POST',
          headers: { 'Content-Type': 'application/json', Accept: 'application/json' },
          cache: 'no-store',
          body: JSON.stringify({ token: saved }),
        });
        if (response.status === 401 || response.status === 403) throw new Error('Owner session expired');
        if (!response.ok) {
          console.warn(`Owner session verification temporarily unavailable (${response.status}); keeping the saved session active.`);
          return;
        }
        if (active) {
          setOwnerSessionToken(saved);
          setIsLoggedIn(true);
        }
      } catch (error) {
        if (error instanceof Error && error.message === 'Owner session expired') {
          localStorage.removeItem('zyora_owner_panel_session_v2');
          if (active) {
            setOwnerSessionToken('');
            setIsLoggedIn(false);
          }
        } else {
          console.warn('Owner session verification temporarily failed; keeping the saved session active.', error);
        }
      } finally {
        if (active) setAuthChecked(true);
      }
    };
    void verifySavedSession();
    return () => {
      active = false;
    };
  }, []);

  const handleLoginSuccess = (token: string) => {
    localStorage.setItem('zyora_owner_panel_session_v2', token);
    setOwnerSessionToken(token);
    setIsLoggedIn(true);
  };

  const [systemExpanded, setSystemExpanded] = useState(false);
  const handleLogout = () => {
    localStorage.removeItem('zyora_owner_panel_session_v2');
    setOwnerSessionToken('');
    setIsLoggedIn(false);
    setSystemExpanded(false);
    setActiveTab('dashboard');
  };

  const [activeTab, setActiveTab] = useState('dashboard');
  const [isSidebarOpen, setIsSidebarOpen] = useState(true);

  const [users, setUsers] = useState<UserRecord[]>([]);
  // Owner pages must never block cached data behind a loading screen.
  // The last successful snapshot is restored from localStorage after hydration.
  const [loadingUsers, setLoadingUsers] = useState(false);
  const [searchQuery, setSearchQuery] = useState('');
  const [usersPage, setUsersPage] = useState(1);
  const [selectedRoleFilter, setSelectedRoleFilter] = useState('All Roles');
  const [selectedUserStatusFilter, setSelectedUserStatusFilter] = useState<'All' | 'Online' | 'Offline' | 'Banned'>('All');

  const [isTagModalOpen, setIsTagModalOpen] = useState(false);
  const [selectedTagUserData, setSelectedTagUserData] = useState<UserRecord | null>(null);
  const [selectedManageUser, setSelectedManageUser] = useState<any | null>(null);
  const [isUserProfileEditOpen, setIsUserProfileEditOpen] = useState(false);
  const [editedUserName, setEditedUserName] = useState('');
  const [editedUserImage, setEditedUserImage] = useState('');

  const [feedbacks, setFeedbacks] = useState<any[]>([]);
  const [supportChats, setSupportChats] = useState<any[]>([]);
  const [daisyEnabled, setDaisyEnabled] = useState(true);
  const [privateMessages, setPrivateMessages] = useState<any[]>([]);
  const [loadingPrivateMessages, setLoadingPrivateMessages] = useState(false);
  const [officialHistory, setOfficialHistory] = useState<any[]>([]);
  const [masterWalletHistory, setMasterWalletHistory] = useState<any[]>([]);
  const [luckyBagHistory, setLuckyBagHistory] = useState<any[]>([]);
  // Startup server reads are serialized: shared MongoDB snapshot first, users second.
  const [sharedSnapshotLoaded, setSharedSnapshotLoaded] = useState(false);

  useEffect(() => {
    let isMounted = true;
    const initData = async () => {
      try {
        const [localFeedbacks, localChats, localLuckyRows] = await Promise.all([
          loadAllFeedbacksFromIndexedDB(),
          loadAllSupportChatsFromIndexedDB(),
          loadLuckyBagHistory(),
        ]);
        if (!isMounted) return;
        if (localFeedbacks.length) setFeedbacks(localFeedbacks.sort((a, b) => Number(b.timestamp || 0) - Number(a.timestamp || 0)));
        if (localChats.length) setSupportChats(localChats.sort((a, b) => Number(b.timestamp || 0) - Number(a.timestamp || 0)));
        if (localLuckyRows.length) setLuckyBagHistory(localLuckyRows);
      } catch (error) {
        console.error('Owner local cache restore failed:', error);
      }
    };
    void initData();
    return () => { isMounted = false; };
  }, []);

  useEffect(() => {
    if (!isLoggedIn || !ownerSessionToken) return;
    setSharedSnapshotLoaded(false);
    let active = true;
    const knownKeys = new Set<string>();
    const serverVersions = new Map<string, number>();
    const handleSharedRecords = async (payload: any) => {
      if (!active || !Array.isArray(payload?.records)) return;
      const grouped = new Map<string, any[]>();
      payload.records.forEach((entry: any) => {
        if (!entry?.store || !entry?.record) return;
        const list = grouped.get(String(entry.store)) || [];
        const sharedRecord = { ...entry.record, updatedAt: Number(entry.updatedAt || entry.record.updatedAt || 0) };
        list.push(sharedRecord);
        grouped.set(String(entry.store), list);
        const config = OWNER_SHARED_DB_STORES.find((item) => item.store === String(entry.store));
        const keyField = config?.key || 'id';
        if (entry.record[keyField] != null) {
          const key = String(entry.store) + ':' + String(entry.record[keyField]);
          knownKeys.add(key);
          serverVersions.set(key, Number(entry.updatedAt || entry.record.updatedAt || entry.record.timestamp || entry.record.createdAt || 0));
        }
      });
      for (const config of OWNER_SHARED_DB_STORES) {
        const rows = grouped.get(config.store) || [];
        if (rows.length) await writeOwnerSharedStore(config, rows);
      }
      const feedbackRows = grouped.get('userFeedbacks') || [];
      if (feedbackRows.length) setFeedbacks((prev) => {
        const map = new Map<string, any>(prev.map((row) => [String(row.id), row]));
        feedbackRows.forEach((row) => map.set(String(row.id), { ...map.get(String(row.id)), ...row }));
        return Array.from(map.values()).sort((x, y) => Number(y.timestamp || 0) - Number(x.timestamp || 0));
      });
      const supportRows = grouped.get('supportChats') || [];
      if (supportRows.length) setSupportChats((prev) => {
        const map = new Map<string, any>(prev.map((row) => [String(row.userId), row]));
        supportRows.forEach((row) => {
          const id = String(row.userId); const old = map.get(id);
          if (!old || Number(row.timestamp || 0) >= Number(old.timestamp || 0)) map.set(id, { ...old, ...row });
        });
        return Array.from(map.values()).sort((x, y) => Number(y.timestamp || 0) - Number(x.timestamp || 0));
      });
      const privateRows = grouped.get('privateMessages') || [];
      if (privateRows.length) setPrivateMessages((prev) => {
        const map = new Map<string, any>();
        [...prev, ...privateRows].forEach((row) => { const id = String(row.id || row.senderId + '_' + row.timestamp); map.set(id, { ...row, id }); });
        return Array.from(map.values()).sort((x, y) => Number(x.timestamp || 0) - Number(y.timestamp || 0));
      });
      const luckyRows = grouped.get('transactions') || [];
      if (luckyRows.length) setLuckyBagHistory((prev) => {
        const map = new Map<string, any>(prev.map((row) => [String(row.id), row]));
        luckyRows.forEach((row) => map.set(String(row.id), { ...map.get(String(row.id)), ...row }));
        return Array.from(map.values()).sort((x, y) => Number(y.createdAt || 0) - Number(x.createdAt || 0));
      });
      const walletRows = grouped.get('transferHistory') || [];
      if (walletRows.length) setMasterWalletHistory((prev) => {
        const map = new Map<string, any>(prev.map((row) => [String(row.id), row]));
        walletRows.forEach((row) => map.set(String(row.id), { ...map.get(String(row.id)), ...row }));
        return Array.from(map.values()).sort((x, y) => Number(y.timestamp || 0) - Number(x.timestamp || 0));
      });
      if (payload.snapshot === true && !payload.error) {
        const missing: any[] = [];
        for (const config of OWNER_SHARED_DB_STORES) {
          const rows = await readOwnerSharedStore(config);
          rows.forEach((record) => {
            const key = String(config.store) + ':' + String(record?.[config.key]);
            const localVersion = Number(record?.updatedAt || record?.timestamp || record?.createdAt || 0);
            if (record?.[config.key] != null && (!knownKeys.has(key) || localVersion > Number(serverVersions.get(key) || 0))) {
              missing.push({ store: config.store, record, updatedAt: Number(record.updatedAt || record.timestamp || record.createdAt || Date.now()) });
              knownKeys.add(key);
            }
          });
        }
        for (let offset = 0; offset < missing.length; offset += 100) {
          await fetch(apiUrl('/api/owner/shared-records'), {
            method: 'POST',
            headers: { 'Content-Type': 'application/json', Authorization: `Bearer ${ownerSessionToken}` },
            body: JSON.stringify({ records: missing.slice(offset, offset + 100) }),
          });
        }
      }
    };
    const loadSnapshot = async () => {
      try {
        let since = 0;
        for (const config of OWNER_SHARED_DB_STORES) {
          const rows = await readOwnerSharedStore(config);
          for (const row of rows) since = Math.max(since, Number(row?.updatedAt || row?.timestamp || row?.createdAt || 0));
        }
        since = Math.max(0, since - 1);
        const endpoint = since > 0
          ? apiUrl(`/api/owner/shared-records?since=${encodeURIComponent(String(since))}`)
          : apiUrl('/api/owner/shared-records');
        const response = await fetch(endpoint, {
          headers: { Accept: 'application/json', Authorization: `Bearer ${ownerSessionToken}` },
          cache: 'no-store',
        });
        if (!response.ok) throw new Error(`Owner shared data request failed: ${response.status}`);
        await handleSharedRecords(await response.json());
      } catch (error) {
        console.error('Owner MongoDB delta sync failed:', error);
      } finally {
        if (active) setSharedSnapshotLoaded(true);
      }
    };
    void loadSnapshot();
    return () => { active = false; };
  }, [isLoggedIn, ownerSessionToken]);

  useEffect(() => {
    if (!isLoggedIn || !ownerSessionToken) return;
    let isMounted = true;
    const loadPrivateMessages = async () => {
      try {
        const cached = await loadOwnerPrivateMessagesFromIndexedDB();
        if (!isMounted || !Array.isArray(cached)) return;
        setPrivateMessages((current) => {
          const byId = new Map<string, any>();
          [...current, ...cached].forEach((message) => {
            if (!message) return;
            const id = String(message.id || `${message.senderId || ''}_${message.timestamp || 0}`);
            byId.set(id, { ...message, id });
          });
          return Array.from(byId.values()).sort((a, b) => Number(a.timestamp || 0) - Number(b.timestamp || 0));
        });
      } catch (error) {
        console.error('Owner private-message cache load failed:', error);
      }
    };
    void loadPrivateMessages();
    return () => { isMounted = false; };
  }, [isLoggedIn, ownerSessionToken]);

  useEffect(() => {
    if (!ownerSessionToken || !sharedSnapshotLoaded) return;
    let isMounted = true;

    const loadRealUsers = async () => {
      if (!ownerSessionToken) { setLoadingUsers(false); return; }
      try {
        // Restore users instantly. A successful recent snapshot is reused on
        // panel reopen; do not repeat the full paginated users + rooms download.
        let hasWarmUsers = false;
        if (typeof window !== 'undefined') {
          try {
            const cachedUsers = localStorage.getItem('zyora_owner_users_cache_v1');
            if (cachedUsers) {
              const parsedUsers = JSON.parse(cachedUsers);
              if (Array.isArray(parsedUsers) && parsedUsers.length) {
                setUsers(parsedUsers);
                hasWarmUsers = true;
              }
            }
          } catch (cacheReadError) {
            console.warn('Owner users session cache could not be restored:', cacheReadError);
          }
        }
        // Keep cached rows visible while silently reconciling the canonical MongoDB snapshot.
        let fetchedList: UserRecord[] = [];
        let rawUsers: any[] = [];
        let createdRoomAccountIds = new Set<string>();

        try {
          if (!socket.connected) {
            await new Promise<void>((resolve, reject) => {
              const onConnect = () => { cleanup(); resolve(); };
              const onError = (error: Error) => { cleanup(); reject(error); };
              const cleanup = () => {
                socket.off('connect', onConnect);
                socket.off('connect_error', onError);
              };
              socket.once('connect', onConnect);
              socket.once('connect_error', onError);
              socket.connect();
            });
          }
          const subscription: any = await socket.timeout(10000).emitWithAck('owner_panel_subscribe', {
            ownerToken: ownerSessionToken,
          });
          if (!subscription?.ok) throw new Error(subscription?.error || 'Owner session expired.');
          const snapshot: any = await socket.timeout(20000).emitWithAck('owner_users_request');
          if (snapshot?.error) throw new Error(String(snapshot.error));
          rawUsers = Array.isArray(snapshot?.users) ? snapshot.users : [];
          createdRoomAccountIds = new Set(
            (Array.isArray(snapshot?.createdRoomAccountIds) ? snapshot.createdRoomAccountIds : []).map((value: any) => String(value))
          );
        } catch (socketError) {
          console.warn('Owner users Socket.IO snapshot unavailable:', socketError);
          throw socketError;
        }

        // An empty MongoDB Socket.IO snapshot is a valid empty state.
        // Keep the last known list visible if the socket is temporarily unavailable.
        if (rawUsers.length) {
          fetchedList = rawUsers.map((u: any, index: number) => ({
            id: String(u._id || u.id || u.uid || index + 1),
            name: String(u.name || u.displayName || u.userName || 'User'),
            username: String(u.username || u.userName || `@${String(u.name || 'user').toLowerCase().replace(/\\s+/g, '')}`),
            hurryId: String(
              u.accountId ||
                u.accountNumber ||
                u.displayAccountNumber ||
                u.displayUserNumber ||
                u['Account ID'] ||
                u['Account Number'] ||
                u.hurryId ||
                u.zyoraId ||
                u.publicUserId ||
                u.id ||
                u.uid ||
                u.appLongId ||
                u._id ||
                '—'
            ),
            email: String(u.email || u.gmail || u.emailPhone || u.emailAddress || '—'),
            role: String(u.role || 'NORMAL'),
            image: ownerUserImageUrl(ownerUserImageValue(u)),
            longId: String(
              u.longId ||
                u.longID ||
                u.userLongId ||
                u.accountId ||
                u.accountNumber ||
                u.displayAccountNumber ||
                u.publicUserId ||
                u.hurryId ||
                '—'
            ),
            appLongId: String(u.appLongId || u.appLongID || u.uid || u.userId || u._id || '—'),
            vipId: String(u.vipId || u.vipID || u.vipUserId || u.vipAccountId || ''),
            vipIdDays: Number(u.vipIdDays || 0),
            vipIdExpiresAt: Number(u.vipIdExpiresAt || 0),
            vipIdBadge: Boolean(u.vipIdBadge),
            ownerImageTag: String(u.ownerImageTag || ''),
            ownerImageTagExpiresAt: Number(u.ownerImageTagExpiresAt || 0),
            officialHeadTag: Boolean(u.officialHeadTag),
            officialHeadTagExpiresAt: Number(u.officialHeadTagExpiresAt || 0),
            officialTag: Boolean(u.officialTag),
            officialTagExpiresAt: Number(u.officialTagExpiresAt || 0),
            adminTag: Boolean(u.adminTag),
            adminTagExpiresAt: Number(u.adminTagExpiresAt || 0),
            serviceTag: Boolean(u.serviceTag),
            serviceTagExpiresAt: Number(u.serviceTagExpiresAt || 0),
            hostTag: Boolean(u.hostTag || u.isHost),
            isHost: Boolean(u.isHost || u.hostTag),
            coinSellerTag: Boolean(u.coinSellerTag || u.coinSeller || u.sellerTag),
            coinSeller: Boolean(u.coinSeller),
            sellerTag: Boolean(u.sellerTag),
            csTag: Boolean(u.csTag),
            familyRewardTag: Boolean(u.familyRewardTag),
            familyRewardTagImage: String(u.familyRewardTagImage || ''),
            vipTag: Boolean(u.vipTag),
            vipTagExpiresAt: Number(u.vipTagExpiresAt || 0),
            premiumTag: Boolean(u.premiumTag),
            premiumTagExpiresAt: Number(u.premiumTagExpiresAt || 0),
            uid: String(u.uid || u.firebaseUid || u.firebaseUID || u.userId || ''),
            appShortId: String(u.appShortId || u.appShortID || u.shortId || u.shortID || u.id || '—'),
            country: String(u.country || u.countryName || u.profile?.country || u.userData?.country || '—'),
            accountStatus: String(u.accountStatus || u.status || (u.isDeleted ? 'Delete' : u.isActive === false ? 'Delete' : 'Using')),
            isOnline: Boolean(u.isOnline || u.online || u.onlineStatus || u.roomId || u.currentRoomId),
            isBanned: Boolean(u.isBanned || u.isBlocked || /banned|blocked/i.test(String(u.accountStatus || u.status || ''))),
            deviceName: String(u.deviceName || u.deviceModel || u.lastDeviceName || u.device?.name || u.lastDevice?.name || '—'),
            ipAddress: String(u.ipAddress || u.lastIpAddress || u.lastIP || u.ip || u.lastLoginIp || '—'),
            coins: Number(u.coins ?? u.coin ?? u.walletCoins ?? u.balance ?? u.wallet?.coins ?? u.wallet?.coin ?? 0),
            diamonds: Number(u.diamonds ?? u.diamond ?? u.walletDiamonds ?? u.wallet?.diamonds ?? u.wallet?.diamond ?? 0),
            roomsCreated: [u.accountId, u.accountNumber, u.uid, u.firebaseUid, u.userId, u._id, u.id]
              .filter(Boolean)
              .some((value: any) => createdRoomAccountIds.has(String(value)))
              ? 1
              : 0,
          }));
        }

        let currentUserEmail = '';
        let currentUserId = '';
        let currentUserName = '';
        let currentUserPhoto = '';

        if (auth?.currentUser) {
          currentUserEmail = auth.currentUser.email || '';
          currentUserId = auth.currentUser.uid;
          currentUserName = auth.currentUser.displayName || '';
          currentUserPhoto = auth.currentUser.photoURL || '';
        }

        if (typeof window !== 'undefined') {
          const storedEmail = localStorage.getItem('userEmail');
          if (storedEmail && !currentUserEmail) currentUserEmail = storedEmail;

          const localUserData = localStorage.getItem('userData') || localStorage.getItem('user');
          if (localUserData) {
            try {
              const parsed = JSON.parse(localUserData);
              if (parsed.email && !currentUserEmail) currentUserEmail = parsed.email;
              if (parsed.gmail && !currentUserEmail) currentUserEmail = parsed.gmail;
              if (parsed.name && !currentUserName) currentUserName = parsed.name;
              if (parsed.image && !currentUserPhoto) currentUserPhoto = parsed.image;
              if (parsed.accountId || parsed.uid) currentUserId = String(parsed.accountId || parsed.uid);
            } catch (e) {}
          }
        }

        let currentAccountId = '';
        let currentUserUsername = '';
        if (typeof window !== 'undefined') {
          const localUserData = localStorage.getItem('userData') || localStorage.getItem('user');
          if (localUserData) {
            try {
              const parsed = JSON.parse(localUserData);
              currentAccountId = String(
                parsed.accountId ||
                  parsed.accountNumber ||
                  parsed.displayAccountNumber ||
                  parsed.zyoraId ||
                  parsed.hurryId ||
                  parsed.publicUserId ||
                  ''
              );
              currentUserId = String(parsed.uid || parsed.userId || currentUserId || '');
              currentUserName = String(parsed.name || parsed.displayName || parsed.userName || currentUserName || '');
              currentUserUsername = String(parsed.username || parsed.userName || '');
              currentUserPhoto = ownerUserImageUrl(
                parsed.image ||
                  parsed.dp ||
                  parsed.photoURL ||
                  parsed.photoUrl ||
                  parsed.avatar ||
                  parsed.avatarUrl ||
                  parsed.profileImage ||
                  currentUserPhoto ||
                  ''
              );
              if (parsed.email || parsed.gmail) currentUserEmail = String(parsed.email || parsed.gmail);
            } catch (e) {}
          }
        }

        const identityMatches = (u: UserRecord) =>
          (!!currentAccountId && u.hurryId === currentAccountId) ||
          (!!currentUserId && (u.id === currentUserId || u.hurryId === currentUserId)) ||
          (!!currentUserEmail && u.email.toLowerCase() === currentUserEmail.toLowerCase());

        const matchedIndex = fetchedList.findIndex(identityMatches);
        const sessionRecord: UserRecord = {
          id: currentUserId || currentAccountId || currentUserEmail || 'current-session-user',
          name: currentUserName || 'User',
          username: currentUserUsername || (currentUserName ? `@${currentUserName.toLowerCase().replace(/\\s+/g, '')}` : ''),
          hurryId: currentAccountId || currentUserId || '—',
          email: currentUserEmail || '—',
          role: 'NORMAL',
          image: currentUserPhoto,
        };

        if (matchedIndex >= 0) {
          const existing = fetchedList[matchedIndex];
          fetchedList[matchedIndex] = {
            ...existing,
            name: (!existing.name || existing.name === 'User') && sessionRecord.name !== 'User' ? sessionRecord.name : existing.name,
            username: existing.username || sessionRecord.username,
            hurryId: !existing.hurryId || existing.hurryId === '—' ? sessionRecord.hurryId : existing.hurryId,
            email:
              !existing.email ||
              existing.email === '—' ||
              existing.email.endsWith('@hurry.app') ||
              existing.email === 'user@gmail.com'
                ? sessionRecord.email
                : existing.email,
            image: existing.image || sessionRecord.image,
          };
        }

        if (isMounted) {
          // Do not wipe a known-good list if both live sources temporarily
          // return no rows. Keep the last known users visible until recovery.
          if (fetchedList.length > 0) {
            setUsers((previous) => {
              const incomingById = new Map(fetchedList.map((user) => [String(user.id), user]));
              const previousById = new Map(previous.map((user) => [String(user.id), user]));
              let changed = false;
              const merged = previous.map((existing) => {
                const incoming = incomingById.get(String(existing.id));
                if (!incoming) return existing;
                // Preserve the exact row object when its displayed data did not change.
                if (JSON.stringify(existing) === JSON.stringify(incoming)) return existing;
                changed = true;
                return incoming;
              });
              const seen = new Set(previous.map((user) => String(user.id)));
              for (const incoming of fetchedList) {
                const id = String(incoming.id);
                if (!seen.has(id)) {
                  merged.push(incoming);
                  seen.add(id);
                  changed = true;
                }
              }
              const result = changed ? merged : previous;
              if (changed) {
                try {
                  localStorage.setItem('zyora_owner_users_cache_v1', JSON.stringify(result));
                  localStorage.setItem('zyora_owner_users_cache_sync_v1', String(Date.now()));
                } catch (cacheError) {
                  console.warn('Owner users session cache could not be saved:', cacheError);
                }
              }
              return result;
            });
          } else {
            console.warn('Owner users API and XML mirror returned no rows; preserving existing/cached users.');
          }
        }
      } catch (error) {
        console.error('Error loading users:', error);
        // Keep cached/previously rendered users on transient API failures.
      } finally {
        if (isMounted) {
          setLoadingUsers(false);
        }
      }
    };

    void loadRealUsers();
    const refreshUserDelta = async (payload: any) => {
      const uid = String(payload?.uid || payload?.userId || '').trim();
      const accountId = String(payload?.accountId || '').trim();
      if (!uid && !accountId) return;
      const matches = (user: any) =>
        (!!uid && [user.id, user.uid, user.appLongId].some((value) => String(value || '') === uid)) ||
        (!!accountId && [user.hurryId, user.accountId, user.accountNumber].some((value) => String(value || '') === accountId));
      if (payload?.deleted) {
        setUsers((current) => {
          const next = current.filter((user: any) => !matches(user));
          try {
            localStorage.setItem('zyora_owner_users_cache_v1', JSON.stringify(next));
            localStorage.setItem('zyora_owner_users_cache_sync_v1', String(Date.now()));
          } catch (cacheError) {
            console.warn('Owner user deletion cache update skipped:', cacheError);
          }
          return next;
        });
        return;
      }
      try {
        const params = new URLSearchParams();
        if (uid) params.set('uid', uid);
        if (accountId) params.set('accountId', accountId);
        params.set('compact', 'true');
        const response = await fetch(apiUrl(`/api/owner/users?${params.toString()}`), {
          headers: { Accept: 'application/json', Authorization: `Bearer ${ownerSessionToken}` },
          cache: 'no-store',
        });
        if (!response.ok) return;
        const data: any = await response.json();
        const raw = data?.user || data?.users?.[0] || null;
        if (!raw) return;
        const incoming: any = {
          id: String(raw._id || raw.id || raw.uid || uid || accountId),
          uid: String(raw.uid || raw.firebaseUid || raw.firebaseUID || uid || ''),
          name: String(raw.name || raw.displayName || raw.userName || 'User'),
          username: String(raw.username || raw.userName || ''),
          hurryId: String(raw.accountId || raw.accountNumber || raw.displayAccountNumber || raw.displayUserNumber || raw.hurryId || accountId || '—'),
          email: String(raw.email || raw.gmail || raw.emailPhone || raw.emailAddress || '—'),
          role: String(raw.role || raw.userRole || 'NORMAL'),
          image: ownerUserImageUrl(ownerUserImageValue(raw)),
          longId: String(raw.longId || raw.accountId || raw.hurryId || '—'),
          appLongId: String(raw.appLongId || raw.uid || raw.id || uid || '—'),
          vipId: String(raw.vipId || raw.vipID || ''),
          vipIdDays: Number(raw.vipIdDays || 0),
          vipIdExpiresAt: Number(raw.vipIdExpiresAt || 0),
          vipIdBadge: Boolean(raw.vipIdBadge),
          country: String(raw.country || raw.countryName || '—'),
          accountStatus: String(raw.accountStatus || raw.status || (raw.isBlocked ? 'Blocked' : 'Using')),
          isOnline: Boolean(raw.isOnline || raw.online || raw.onlineStatus || raw.roomId || raw.currentRoomId),
          isBanned: Boolean(raw.isBanned || raw.isBlocked || /banned|blocked/i.test(String(raw.accountStatus || raw.status || ''))),
          coins: Number(raw.coins ?? raw.coin ?? raw.wallet?.coins ?? raw.wallet?.coin ?? 0),
          diamonds: Number(raw.diamonds ?? raw.diamond ?? raw.wallet?.diamonds ?? raw.wallet?.diamond ?? 0),
          roomsCreated: 0,
        };
        setUsers((current) => {
          const index = current.findIndex(matches);
          const next = [...current];
          if (index >= 0) next[index] = { ...current[index], ...incoming };
          else next.push(incoming);
          try { localStorage.setItem('zyora_owner_users_cache_v1', JSON.stringify(next)); } catch {}
          return next;
        });
      } catch (error) {
        console.warn('Owner user delta sync skipped:', error);
      }
    };
    // Wallet credits/debits are already committed by the server; apply the
    // authoritative balance event directly to the matching Manage Users row.
    // This is event-driven only: no user-list HTTP refresh or polling.
    const refreshUserWallet = (payload: any) => {
      const userId = String(payload?.userId || payload?.uid || '').trim();
      if (!userId) return;
      const balanceValue = payload?.balance ?? payload?.coins ?? payload?.wallet?.coins;
      const balance = Number(balanceValue);
      if (!Number.isFinite(balance) || balance < 0) return;
      setUsers((current) => {
        let changed = false;
        const next = current.map((user: any) => {
          const ids = [
            user.id, user.uid, user.firebaseUid, user.firebaseUID, user.appLongId,
            user.hurryId, user.accountId, user.accountNumber,
            user.displayAccountNumber, user.displayUserNumber, user.longId
          ].map((value) => String(value || '').trim()).filter(Boolean);
          if (!ids.includes(userId) || Number(user.coins ?? 0) === balance) return user;
          changed = true;
          return { ...user, coins: balance };
        });
        if (changed) {
          try {
            localStorage.setItem('zyora_owner_users_cache_v1', JSON.stringify(next));
            localStorage.setItem('zyora_owner_users_cache_sync_v1', String(Date.now()));
          } catch (cacheError) {
            console.warn('Owner wallet live cache update skipped:', cacheError);
          }
        }
        return changed ? next : current;
      });
    };
    const refreshSellerWallet = (payload: any) => {
      const userId = String(payload?.userId || payload?.uid || '').trim();
      const balance = Number(payload?.balance ?? payload?.sellerBalance ?? payload?.sellerWalletCoins);
      if (!userId || !Number.isFinite(balance) || balance < 0) return;
      setUsers((current) => {
        let changed = false;
        const next = current.map((user: any) => {
          const ids = [user.id, user.uid, user.firebaseUid, user.firebaseUID, user.appLongId, user.hurryId, user.accountId, user.accountNumber, user.longId]
            .map((value) => String(value || '').trim()).filter(Boolean);
          if (!ids.includes(userId) || Number(user.sellerWalletCoins ?? -1) === balance) return user;
          changed = true;
          return { ...user, sellerWalletCoins: balance };
        });
        if (changed) {
          try { localStorage.setItem('zyora_owner_users_cache_v1', JSON.stringify(next)); } catch {}
        }
        return changed ? next : current;
      });
    };
    const refreshUserProfile = (payload: any) => {
      const data = payload?.profile || payload?.user || payload;
      const ids = [payload?.uid, payload?.userId, payload?.accountId, payload?.id, data?.uid, data?.userId, data?.accountId, data?.id]
        .map((value) => String(value || '').trim()).filter(Boolean);
      if (!ids.length) return;
      setUsers((current) => {
        let changed = false;
        const next = current.map((user: any) => {
          const userIds = [user.id, user.uid, user.firebaseUid, user.firebaseUID, user.appLongId, user.hurryId, user.accountId, user.accountNumber, user.longId]
            .map((value) => String(value || '').trim()).filter(Boolean);
          if (!userIds.some((id) => ids.includes(id))) return user;
          const patch: any = {};
          if (data.name !== undefined || data.displayName !== undefined || data.userName !== undefined) patch.name = String(data.name || data.displayName || data.userName || user.name);
          if (data.image !== undefined || data.dp !== undefined || data.avatar !== undefined || data.photoURL !== undefined) {
            patch.image = ownerUserImageUrl(ownerUserImageValue({ ...user, ...data }));
          }
          if (data.country !== undefined || data.countryName !== undefined) patch.country = String(data.country || data.countryName || '');
          if (data.vipId !== undefined || data.vipID !== undefined) patch.vipId = String(data.vipId || data.vipID || '');
          if (data.vipIdDays !== undefined) patch.vipIdDays = Number(data.vipIdDays || 0);
          if (data.vipIdExpiresAt !== undefined) patch.vipIdExpiresAt = Number(data.vipIdExpiresAt || 0);
          if (data.vipIdBadge !== undefined) patch.vipIdBadge = Boolean(data.vipIdBadge);
          if (data.level !== undefined || data.userLevel !== undefined || data.lv !== undefined) patch.level = Number(data.level ?? data.userLevel ?? data.lv ?? 0);
          if (data.levelExp !== undefined || data.exp !== undefined) patch.levelExp = Number(data.levelExp ?? data.exp ?? 0);
          if (!Object.keys(patch).length) return user;
          changed = true;
          return { ...user, ...patch };
        });
        if (changed) {
          try { localStorage.setItem('zyora_owner_users_cache_v1', JSON.stringify(next)); } catch {}
        }
        return changed ? next : current;
      });
    };
    const onUniversalEvent = (envelope: any) => {
      if (!envelope || Number(envelope.schemaVersion) !== 1 || !envelope.action) return;
      const payload = envelope.payload;
      if (envelope.action === 'owner_users_changed') refreshUserDelta(payload);
      else if (envelope.action === 'wallet_balance_updated') refreshUserWallet(payload);
      else if (envelope.action === 'seller_wallet_balance_updated') refreshSellerWallet(payload);
      else if (envelope.action === 'profile_updated' || envelope.action === 'level_exp_updated') refreshUserProfile(payload);
    };
    // Owner Panel receives all live account changes from the same versioned stream.
    socket.on('zyora_universal_event', onUniversalEvent);
    if (!socket.connected) socket.connect();

    const unsubscribe = onAuthStateChanged(auth, (authUser) => {
      if (authUser?.email) {
        setUsers((prev) =>
          prev.map((u) => {
            if (u.id === authUser.uid || u.hurryId === authUser.uid) {
              return { ...u, email: authUser.email || u.email };
            }
            return u;
          })
        );
      }
    });

    return () => {
      isMounted = false;
      socket.off('zyora_universal_event', onUniversalEvent);
      unsubscribe();
    };
  }, [ownerSessionToken, sharedSnapshotLoaded]);

  const handleSearchQueryChange = async (e: React.ChangeEvent<HTMLInputElement>) => {
    const val = e.target.value;
    setSearchQuery(val);
    setUsersPage(1);
  };

  const filteredUsers = users
    .filter((u) => {
      const q = searchQuery.trim().toLowerCase();
      const userData = u as any;
      const name = String(userData.name || userData.displayName || 'User').toLowerCase();
      const username = String(userData.username || userData.userName || '').toLowerCase();
      const email = String(userData.email || userData.gmail || userData.emailAddress || '').toLowerCase();
      // Search every stable identity, not only the displayed public ID.
      // Firebase UID / appLongId searches previously returned a false empty list.
      const searchableIds = [
        userData.hurryId, userData.accountId, userData.accountNumber,
        userData.displayAccountNumber, userData.displayUserNumber,
        userData.publicUserId, userData.zyoraId, userData.id, userData._id,
        userData.uid, userData.firebaseUid, userData.firebaseUID,
        userData.appLongId, userData.longId, userData.longID
      ].filter(Boolean).join(' ').toLowerCase();
      const matchesSearch = !q || name.includes(q) || username.includes(q) || email.includes(q) || searchableIds.includes(q);
      const role = String(userData.role || 'NORMAL').toUpperCase();
      const matchesRole = selectedRoleFilter === 'All Roles' || role === selectedRoleFilter.toUpperCase();
      const isBanned = Boolean(
        userData.isBanned || userData.isBlocked || /banned|blocked/i.test(String(userData.accountStatus || userData.state || ''))
      );
      const isOnline = Boolean(userData.isOnline || userData.online || userData.onlineStatus || userData.roomId || userData.currentRoomId);
      const matchesStatus =
        selectedUserStatusFilter === 'All' ||
        (selectedUserStatusFilter === 'Banned' && isBanned) ||
        (selectedUserStatusFilter === 'Online' && !isBanned && isOnline) ||
        (selectedUserStatusFilter === 'Offline' && !isBanned && !isOnline);
      return matchesSearch && matchesRole && matchesStatus;
    })
    .sort((a, b) => a.name.localeCompare(b.name, undefined, { sensitivity: 'base' }));

  const usersPageSize = 20;
  const usersPageCount = Math.max(1, Math.ceil(filteredUsers.length / usersPageSize));
  const paginatedUsers = filteredUsers.slice((usersPage - 1) * usersPageSize, usersPage * usersPageSize);

  if (!authChecked) {
    return (
      <div className="min-h-screen flex items-center justify-center bg-[#1a1c29]">
        <div className="animate-spin rounded-full h-10 w-10 border-b-2 border-white"></div>
      </div>
    );
  }

  if (!isLoggedIn) {
    return <LoginForm onLoginSuccess={handleLoginSuccess} />;
  }

  return (
    <div className="flex h-screen bg-[#f5f6f8] font-sans overflow-hidden">
      <aside className="zyora-owner-sidebar fixed inset-y-0 left-0 z-50 w-[260px] bg-[#1a1c29] flex flex-col flex-shrink-0 h-full overflow-y-auto border-r border-[#2a2d3e] translate-x-0">
        <div className="p-6 pb-4 flex items-center justify-between">
          <div>
            <h1 className="text-white text-[19px] font-extrabold tracking-wide drop-shadow-md">Zyora App</h1>
            <p className="text-[10px] text-gray-300 font-bold tracking-widest mt-0.5">ADMINISTRATION</p>
          </div>
        </div>

        <nav className="flex-1 mt-2 space-y-1 pb-6">
          <div
            className="flex items-center gap-3 px-6 py-3 text-[14px] font-bold text-white hover:bg-white/5 cursor-pointer transition-colors"
            onClick={() => setActiveTab('dashboard')}
          >
            <span className="text-[16px] drop-shadow-md">🏠</span>
            <span>Dashboard</span>
          </div>

          <SidebarCategory
            icon="👥"
            title="User Center"
            activeItem={activeTab}
            setActiveItem={setActiveTab}
            setIsSidebarOpen={setIsSidebarOpen}
            items={[
              { id: 'manage_users', label: 'Manage Users', icon: '👤' },
              { id: 'user_detail', label: 'User Detail', icon: '🔎' },
              { id: 'user_ip_search', label: 'Search IP', icon: '🌐' },
            ]}
          />
          <SidebarCategory
            icon="🎙️"
            title="Live Rooms"
            activeItem={activeTab}
            setActiveItem={setActiveTab}
            setIsSidebarOpen={setIsSidebarOpen}
            items={[{ id: 'manage_rooms', label: 'Manage Rooms', icon: '📻' }]}
          />
          <SidebarCategory
            icon="🛒"
            title="Store"
            activeItem={activeTab}
            setActiveItem={setActiveTab}
            setIsSidebarOpen={setIsSidebarOpen}
            items={[
              { id: 'themes', label: 'Themes', icon: '🎨' },
              { id: 'gift_catalog', label: 'Gift Catalogue', icon: '🎁' },
            ]}
          />
          <SidebarCategory
            icon="💰"
            title="Economy"
            activeItem={activeTab}
            setActiveItem={setActiveTab}
            setIsSidebarOpen={setIsSidebarOpen}
            items={[
              { id: 'wallet', label: 'Master Wallet', icon: '💳' },
              { id: 'seller_center', label: 'Seller Center', icon: '🛒' },
              { id: 'user_recharge', label: 'User Recharge', icon: '💰' },
            ]}
          />
          <SidebarCategory
            icon="📁"
            title="Content"
            activeItem={activeTab}
            setActiveItem={setActiveTab}
            setIsSidebarOpen={setIsSidebarOpen}
            items={[
              { id: 'banners', label: 'Banners', icon: '🖼️' },
            ]}
          />
          <SidebarCategory
            icon="🛡️"
            title="Moderation"
            activeItem={activeTab}
            setActiveItem={setActiveTab}
            setIsSidebarOpen={setIsSidebarOpen}
            items={[
              { id: 'feedback', label: 'User Feedback', icon: '💬' },
              { id: 'account_deletions', label: 'Account Deletions', icon: '🗑️' },
              { id: 'reports', label: 'Reports', icon: '🚫' },
              { id: 'bans', label: 'ID Ban', icon: '⛔' },
              { id: 'official_msg', label: 'Official Msg', icon: '📢' },
              { id: 'posts', label: 'Post', icon: '📝' },
            ]}
          />
          <SidebarCategory
            icon="⚙️"
            title="Platform"
            activeItem={activeTab}
            setActiveItem={setActiveTab}
            setIsSidebarOpen={setIsSidebarOpen}
            items={[
              { id: 'analytics', label: 'Analytics', icon: '📊' },
            ]}
          />

          <SidebarCategory
            icon="🎮"
            title="Game Management"
            activeItem={activeTab}
            setActiveItem={setActiveTab}
            setIsSidebarOpen={setIsSidebarOpen}
            items={[
              { id: 'game_wild_party', label: 'Wild Party', icon: '🦁' },
              { id: 'game_fruit_rottle', label: 'Fruit Rottle', icon: '🍎' },
              { id: 'game_dragon_battle', label: 'Dragon Battle', icon: '🐉' },
              { id: 'game_lucky_777', label: 'Lucky 777', icon: '🎰' },
            ]}
          />

          <div className="mt-2">
            <button type="button" onClick={() => setSystemExpanded((value) => !value)} aria-expanded={systemExpanded}
              className="flex w-full items-center gap-3 px-6 py-3 text-left text-[14px] font-bold text-white hover:bg-white/5 transition-colors">
              <span className="text-[16px] drop-shadow-md">🛠️</span><span>System</span>
              <ChevronDown className={`ml-auto h-4 w-4 opacity-70 transition-transform ${systemExpanded ? 'rotate-180' : ''}`} />
            </button>
            {systemExpanded && <button type="button" onClick={handleLogout}
              className="w-full border-l-[3px] border-transparent py-2.5 pl-[52px] text-left text-[13px] font-bold text-gray-300 transition-colors hover:bg-white/5 hover:text-white">Logout</button>}
          </div>
        </nav>
      </aside>

      <main className="zyora-owner-main flex-1 flex flex-col h-full bg-[#f5f6f8] overflow-hidden md:pl-[260px]">
        {activeTab === 'dashboard' && (
          <Dashboard
            users={users}
            feedbacks={feedbacks}
            supportChats={supportChats}
            privateMessages={privateMessages}
            loadingUsers={loadingUsers}
            onNavigate={setActiveTab}
            userImageUrl={ownerUserImageUrl}
            apiBase={ROOM_API_BASE}
          />
        )}

        {activeTab === 'manage_users' && (
          <ManageUsers
            ownerSessionToken={ownerSessionToken}
            users={users}
            selectedManageUser={selectedManageUser}
            setSelectedManageUser={setSelectedManageUser}
            loadingUsers={loadingUsers}
            searchQuery={searchQuery}
            handleSearchQueryChange={handleSearchQueryChange}
            selectedUserStatusFilter={selectedUserStatusFilter}
            setSelectedUserStatusFilter={setSelectedUserStatusFilter}
            selectedRoleFilter={selectedRoleFilter}
            setSelectedRoleFilter={setSelectedRoleFilter}
            setUsersPage={setUsersPage}
            usersPage={usersPage}
            usersPageSize={usersPageSize}
            usersPageCount={usersPageCount}
            paginatedUsers={paginatedUsers}
            filteredUsers={filteredUsers}
            ownerUserImageUrl={ownerUserImageUrl}
          />
        )}

        {activeTab === 'user_detail' && <UserDetailTab users={users} ownerSessionToken={ownerSessionToken} />}

        {activeTab === 'user_ip_search' && <UserIpSearchTab users={users} loadingUsers={loadingUsers} />}

        {activeTab === 'manage_rooms' && (
          <div className="flex min-h-0 flex-1">
            <ManageRooms ownerSessionToken={ownerSessionToken} />
          </div>
        )}

        {activeTab === 'seller_center' && (
          <SellerCenterUsers
            ownerSessionToken={ownerSessionToken}
            onOpenUser={(seller) => {
              const matched = users.find((user: any) =>
                [user.id, user.uid, user.hurryId, user.appLongId, user.longId, user.accountId]
                  .filter(Boolean)
                  .some((value: any) => [seller.uid, seller.accountId, seller.id].filter(Boolean).includes(String(value)))
              );
              setSelectedManageUser(
                matched
                  ? { ...matched, coins: seller.coins }
                  : {
                      id: seller.id,
                      uid: seller.uid,
                      accountId: seller.accountId,
                      name: seller.name,
                      image: seller.image,
                      username: '',
                      email: '',
                      coins: seller.coins,
                      accountStatus: seller.active ? 'Active' : 'Inactive',
                    }
              );
              setActiveTab('manage_users');
            }}
          />
        )}

        {(activeTab === 'game_wild_party' || activeTab === 'game_fruit_rottle' || activeTab === 'game_dragon_battle' || activeTab === 'game_lucky_777') && (
          <GameManagementTab
            activeTab={activeTab}
            isLoggedIn={isLoggedIn}
            ownerSessionToken={ownerSessionToken}
          />
        )}

        {activeTab === 'themes' && <ThemesTab />}

        {activeTab === 'gift_catalog' && (
          <div className="p-5 md:p-6 w-full h-full overflow-y-auto">
            <h2 className="mb-5 text-xl font-bold text-slate-800">Gift Catalogue</h2>
            <OwnerAssetsPanel ownerSessionToken={ownerSessionToken} users={users} />
          </div>
        )}

        {activeTab === 'user_recharge' && <UserRechargeTab ownerSessionToken={ownerSessionToken} />}

        {activeTab === 'wallet' && (
          <MasterWalletTab
            ownerSessionToken={ownerSessionToken}
            masterWalletHistory={masterWalletHistory}
            setMasterWalletHistory={setMasterWalletHistory}
          />
        )}

        {activeTab === 'reports' && <Reports ownerSessionToken={ownerSessionToken} />}

        {activeTab === 'bans' && (
          <div className="h-full w-full overflow-y-auto">
            <OwnerBan />
          </div>
        )}

        {activeTab === 'feedback' && <FeedbackTab feedbacks={feedbacks} />}

        {activeTab === 'account_deletions' && <AccountDeletionsTab ownerSessionToken={ownerSessionToken} />}

        {activeTab === 'official_msg' && <OfficialMsgTab officialHistory={officialHistory} />}

        {activeTab === 'posts' && <DiscoverPostsTab />}

        {activeTab === 'banners' && <BannerTab ownerSessionToken={ownerSessionToken} />}

        {activeTab === 'analytics' && (
          <AnalysisTab
            users={users}
            feedbacks={feedbacks}
            supportChats={supportChats}
            privateMessages={privateMessages}
            masterWalletHistory={masterWalletHistory}
            luckyBagHistory={luckyBagHistory}
            officialHistory={officialHistory}
            loadingUsers={loadingUsers}
            apiBase={ROOM_API_BASE}
          />
        )}

        {activeTab !== 'wallet' &&
          activeTab !== 'manage_users' &&
          activeTab !== 'user_detail' &&
          activeTab !== 'user_ip_search' &&
          activeTab !== 'game_wild_party' &&
          activeTab !== 'game_fruit_rottle' &&
          activeTab !== 'game_dragon_battle' &&
          activeTab !== 'game_lucky_777' &&
          activeTab !== 'themes' &&
          activeTab !== 'gift_catalog' &&
          activeTab !== 'feedback' &&
          activeTab !== 'account_deletions' &&
          activeTab !== 'official_msg' &&
          activeTab !== 'posts' &&
          activeTab !== 'banners' &&
          activeTab !== 'reports' &&
          activeTab !== 'bans' &&
          activeTab !== 'analytics' &&
          activeTab !== 'dashboard' && (
            <div className="p-8 max-w-5xl mx-auto w-full">
              <div className="bg-white p-8 rounded-3xl shadow-sm border border-slate-100">
                <h2 className="text-xl font-bold text-slate-800 capitalize">{activeTab.replace(/_/g, ' ')}</h2>
                <p className="text-slate-500 mt-2">This section is active and ready for configuration.</p>
              </div>
            </div>
          )}
      </main>

      <OwnerUserModals
        isTagModalOpen={isTagModalOpen}
        setIsTagModalOpen={setIsTagModalOpen}
        selectedTagUserData={selectedTagUserData}
        setSelectedTagUserData={setSelectedTagUserData}
        isUserProfileEditOpen={isUserProfileEditOpen}
        setIsUserProfileEditOpen={setIsUserProfileEditOpen}
        editedUserName={editedUserName}
        setEditedUserName={setEditedUserName}
        editedUserImage={editedUserImage}
        setEditedUserImage={setEditedUserImage}
        setUsers={setUsers}
      />
    </div>
  );
}

