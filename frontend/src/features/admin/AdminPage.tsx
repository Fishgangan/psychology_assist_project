import { useEffect, useState } from 'react'
import { Link } from 'react-router-dom'
import { fetchOverview, fetchRiskStats } from '../../api/admin'
import type { RiskStats, StatsOverview } from '../../api/admin'
import SessionsTab from './SessionsTab'
import UsersTab from './UsersTab'

type Tab = 'overview' | 'users' | 'sessions'

const RISK_META: Record<string, { label: string; color: string; bar: string }> = {
  '0': { label: '稳定', color: 'text-emerald-600', bar: 'bg-emerald-400' },
  '1': { label: '需要关注', color: 'text-amber-600', bar: 'bg-amber-400' },
  '2': { label: '需要支持', color: 'text-rose-600', bar: 'bg-rose-400' },
  未知: { label: '未识别', color: 'text-slate-500', bar: 'bg-slate-300' },
  未分析: { label: '未分析', color: 'text-slate-400', bar: 'bg-slate-200' },
}

export default function AdminPage() {
  const [tab, setTab] = useState<Tab>('overview')
  const [overview, setOverview] = useState<StatsOverview | null>(null)
  const [risk, setRisk] = useState<RiskStats | null>(null)
  const [error, setError] = useState<string | null>(null)

  useEffect(() => {
    Promise.all([fetchOverview(), fetchRiskStats()])
      .then(([overviewData, riskData]) => {
        setOverview(overviewData)
        setRisk(riskData)
      })
      .catch((err: unknown) => setError(err instanceof Error ? err.message : '加载失败'))
  }, [])

  const cards = [
    { label: '用户', value: overview?.userCount },
    { label: '会话', value: overview?.sessionCount },
    { label: '消息', value: overview?.messageCount },
    { label: 'AI 回复', value: overview?.aiMessageCount },
  ]

  const riskEntries = risk
    ? Object.entries(risk.riskLevels).sort((a, b) => a[0].localeCompare(b[0]))
    : []

  return (
    <div className="min-h-screen bg-slate-50">
      <header className="border-b border-slate-200 bg-white">
        <div className="mx-auto flex max-w-6xl items-center justify-between px-6 py-3">
          <div className="flex items-center gap-6">
            <Link to="/chat" className="text-sm text-slate-500 hover:text-emerald-600">
              ← 返回对话
            </Link>
            <h1 className="text-base font-medium text-slate-800">管理后台</h1>
          </div>
          <nav className="flex gap-1 text-sm">
            {([
              ['overview', '概览'],
              ['users', '用户'],
              ['sessions', '会话'],
            ] as [Tab, string][]).map(([key, label]) => (
              <button
                key={key}
                type="button"
                onClick={() => setTab(key)}
                className={`rounded-lg px-3 py-1.5 ${
                  tab === key ? 'bg-emerald-50 text-emerald-700' : 'text-slate-500 hover:bg-slate-50'
                }`}
              >
                {label}
              </button>
            ))}
          </nav>
        </div>
      </header>

      <main className="mx-auto max-w-6xl px-6 py-6">
        {error && <p className="mb-4 rounded-lg bg-rose-50 px-3 py-2 text-sm text-rose-600">{error}</p>}

        {tab === 'overview' && (
          <div className="space-y-6">
            <div className="grid grid-cols-2 gap-4 lg:grid-cols-4">
              {cards.map((card) => (
                <div key={card.label} className="rounded-xl border border-slate-200 bg-white px-4 py-4">
                  <p className="text-xs text-slate-400">{card.label}</p>
                  <p className="mt-1 text-2xl font-semibold text-slate-800">{card.value ?? '—'}</p>
                </div>
              ))}
            </div>

            <div className="rounded-xl border border-slate-200 bg-white px-5 py-4">
              <div className="flex items-baseline justify-between">
                <h2 className="text-sm font-medium text-slate-700">会话风险分布</h2>
                <span className="text-xs text-slate-400">共 {risk?.total ?? 0} 个会话</span>
              </div>
              <div className="mt-4 space-y-3">
                {riskEntries.map(([level, count]) => {
                  const meta = RISK_META[level] ?? { label: level, color: 'text-slate-500', bar: 'bg-slate-300' }
                  const percent = risk && risk.total > 0 ? Math.round((count / risk.total) * 100) : 0
                  return (
                    <div key={level}>
                      <div className="flex justify-between text-xs">
                        <span className={meta.color}>{meta.label}</span>
                        <span className="text-slate-400">
                          {count}（{percent}%）
                        </span>
                      </div>
                      <div className="mt-1 h-2 w-full overflow-hidden rounded-full bg-slate-100">
                        <div className={`h-full ${meta.bar}`} style={{ width: `${percent}%` }} />
                      </div>
                    </div>
                  )
                })}
                {riskEntries.length === 0 && (
                  <p className="text-xs text-slate-400">还没有情绪分析数据</p>
                )}
              </div>
            </div>
          </div>
        )}

        {tab === 'users' && <UsersTab />}
        {tab === 'sessions' && <SessionsTab />}
      </main>
    </div>
  )
}
