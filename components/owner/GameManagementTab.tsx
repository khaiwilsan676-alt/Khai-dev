'use client';

import React, { useEffect, useState } from 'react';
import { apiUrl } from '@/src/lib/api';

type GameTab = 'game_wild_party' | 'game_fruit_rottle' | 'game_dragon_battle' | 'game_lucky_777';
type GameKey = 'wildparty' | 'fruitparty' | 'dragonbattle' | 'lucky777';

type GameManagementTabProps = {
  activeTab: GameTab;
  isLoggedIn: boolean;
  ownerSessionToken: string;
};

const GAMES: Record<GameTab, { key: GameKey; title: string }> = {
  game_wild_party: { key: 'wildparty', title: 'Wild Party' },
  game_fruit_rottle: { key: 'fruitparty', title: 'Fruit Rottle' },
  game_dragon_battle: { key: 'dragonbattle', title: 'Dragon Battle' },
  game_lucky_777: { key: 'lucky777', title: 'Lucky 777' },
};

export default function GameManagementTab({
  activeTab,
  isLoggedIn,
  ownerSessionToken,
}: GameManagementTabProps) {
  const [winningChances, setWinningChances] = useState<Partial<Record<GameKey, string>>>({});
  const [stats, setStats] = useState<Record<string, any>>({});
  const [loading, setLoading] = useState(false);
  const [saving, setSaving] = useState(false);
  const [message, setMessage] = useState('');
  const selectedGame = GAMES[activeTab];
  const winningChance = winningChances[selectedGame.key] ?? '10';
  const selectedStats = stats[selectedGame.key] || {};
  const totalBet = Number(selectedStats.totalBet || 0);
  const totalPayout = Number(selectedStats.totalPayout || 0);
  const roundNetProfit = totalBet - totalPayout;
  const coinLabel = (value: number) => value.toLocaleString('en-IN');

  useEffect(() => {
    if (!isLoggedIn || !ownerSessionToken) return;
    let active = true;
    setLoading(true);
    fetch(apiUrl('/api/owner/game-management'), {
      method: 'GET',
      headers: { Authorization: `Bearer ${ownerSessionToken}` },
      cache: 'no-store',
    })
      .then(async response => {
        const payload = await response.json().catch(() => ({}));
        if (!response.ok) throw new Error(payload.error || 'Could not load game settings.');
        if (!active) return;
        const next: Partial<Record<GameKey, string>> = {};
        for (const key of Object.keys(GAMES).map(tab => GAMES[tab as GameTab].key)) {
          const value = payload.probabilities?.[key];
          if (Number.isFinite(Number(value))) next[key] = String(value);
        }
        setWinningChances(next);
        setStats(payload.stats || {});
      })
      .catch(error => {
        if (active) setMessage(error instanceof Error ? error.message : 'Could not load game settings.');
      })
      .finally(() => { if (active) setLoading(false); });
    return () => { active = false; };
  }, [isLoggedIn, ownerSessionToken]);

  const saveProbability = async () => {
    const percent = Number(winningChance);
    if (!Number.isInteger(percent) || percent < 0 || percent > 100) {
      setMessage('Enter a whole percentage from 0 to 100.');
      return;
    }
    if (!ownerSessionToken) {
      setMessage('Owner session expired. Please sign in again.');
      return;
    }
    setSaving(true);
    setMessage('');
    try {
      const response = await fetch(apiUrl('/api/owner/game-probability'), {
        method: 'POST',
        headers: {
          'Content-Type': 'application/json',
          Authorization: `Bearer ${ownerSessionToken}`,
        },
        body: JSON.stringify({ game: selectedGame.key, percent }),
      });
      const payload = await response.json().catch(() => ({}));
      if (!response.ok) throw new Error(payload.error || 'Could not save game probability.');
      setWinningChances(previous => ({ ...previous, [selectedGame.key]: String(payload.percent ?? percent) }));
      setMessage('Saved to MongoDB.');
    } catch (error) {
      setMessage(error instanceof Error ? error.message : 'Could not save game probability.');
    } finally {
      setSaving(false);
    }
  };

  return (
    <div className="h-full w-full overflow-y-auto bg-[#f5f6f8]">
      <div className="mx-auto w-full max-w-7xl space-y-6 p-5 md:p-8">
        <div className="grid grid-cols-1 gap-4 sm:grid-cols-2 xl:grid-cols-4">
          {[
            ['Total Users', coinLabel(Number(selectedStats.totalUsers || 0))],
            ['Round Number', selectedStats.round ? `#${selectedStats.round}` : '—'],
            ['Total Loss Coins', coinLabel(totalBet)],
            ['Total Win Coins', coinLabel(totalPayout)],
          ].map(([title, value]) => (
            <div key={title} className="min-w-0 rounded-2xl border border-slate-200 bg-white p-5 shadow-sm">
              <p className="text-xs font-bold uppercase tracking-wide text-slate-500">{title}</p>
              <p className="mt-4 text-3xl font-extrabold tracking-tight text-slate-900">{value}</p>
              {title === 'Total Loss Coins' && (
                <p className={`mt-2 text-xs font-bold ${roundNetProfit >= 0 ? 'text-emerald-700' : 'text-rose-700'}`}>
                  Net {roundNetProfit >= 0 ? 'Profit' : 'Loss'}: {coinLabel(Math.abs(roundNetProfit))} Coins
                </p>
              )}
            </div>
          ))}
        </div>

        <div className="max-w-md">
          <label htmlFor={`game-probability-${selectedGame.key}`} className="mb-3 block text-base font-extrabold text-slate-900">Game Probability</label>
          <div className="flex items-center gap-2">
            <input
              id={`game-probability-${selectedGame.key}`}
              type="number"
              min="0"
              max="100"
              step="1"
              value={winningChance}
              onChange={(event) => setWinningChances((previous) => ({ ...previous, [selectedGame.key]: event.target.value }))}
              className="h-12 w-full rounded-xl border border-slate-300 bg-white px-4 text-lg font-bold text-slate-900 outline-none transition focus:border-[#197477] focus:ring-2 focus:ring-[#197477]/10"
            />
            <span className="text-lg font-bold text-slate-500">%</span>
          </div>
          <button
            type="button"
            onClick={saveProbability}
            disabled={saving || loading}
            className="mt-3 h-11 rounded-xl bg-[#197477] px-6 text-sm font-bold text-white transition hover:bg-[#145f62] disabled:cursor-not-allowed disabled:opacity-60"
          >
            {saving ? 'Saving…' : 'Save'}
          </button>
          {message && <p className="mt-2 text-sm font-medium text-slate-600">{message}</p>}
        </div>
      </div>
    </div>
  );
}
