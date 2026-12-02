import { useCallback, useEffect, useState } from 'react'
import { fetchSessions } from '../../api/admin'
import type { AdminSessionItem } from '../../api/admin'
import { formatEpoch } from '../../lib/format'

const PAGE_SIZE = 10

const RISK_OPTIONS = [
  { value: '', label: '全部风险' },
  { value: '2', label: '风险 2（需要支持）' },
  { value: '1', label: '风险 1（需要关注）' },
  { value: '0', label: '风险 0（稳定）' },
  { value: '-1', label: '未分析（没跑过情绪分析）' },
]

export default function SessionsTab() {
  const [sessions, setSessions] = useState<AdminSessionItem[]>([])
  const [total, setTotal] = useState(0)
  const [pageNum, setPageNum] = useState(1)
  const [userIdInput, setUserIdInput] = useState('')
  const [riskLevel, setRiskLevel] = useState<number | undefined>(undefined)
  const [loading, setLoading] = useState(false)
  const [error, setError] = useState<string | null>(null)
  // 用户 ID 输入防抖：每敲一个数字就打接口没有意义
  const [appliedUserId, setAppliedUserId] = useState('')

  useEffect(() => {
    const timer = window.setTimeout(() => setAppliedUserId(userIdInput.trim()), 300)
    return () => window.clearTimeout(timer)
  }, [userIdInput])

  const load = useCallback(
    async (page: number): Promise<void> => {
      setLoading(true)
      setError(null)
      try {
        // 非纯数字（比如打到一半是 "1a"）不发给后端，否则 Long 解析失败会直接报参数错误
        const userId = /^\d+$/.test(appliedUserId) ? Number(appliedUserId) : undefined
        const data = await fetchSessions(page, PAGE_SIZE, userId, riskLevel)
        setSessions(data.records)
        setTotal(data.total)
        setPageNum(page)
      } catch (err) {
        setError(err instanceof Error ? err.message : '加载失败')
      } finally {
        setLoading(false)
      }
    },
    [riskLevel, appliedUserId],
  )

  useEffect(() => {
    void load(1)
  }, [load])

  const totalPages = Math.max(1, Math.ceil(total / PAGE_SIZE))

  return (
    <div>
      <div className="mb-4 flex flex-wrap items-center gap-3">
        <input
          value={userIdInput}
          onChange={(event) => setUserIdInput(event.target.value)}
          placeholder="按用户 ID 过滤"
          className="w-40 rounded-lg border border-slate-200 px-3 py-2 text-sm outline-none focus:border-emerald-400"
        />
        <select
          value={riskLevel ?? ''}
          onChange={(event) =>
            setRiskLevel(event.target.value === '' ? undefined : Number(event.target.value))
          }
          className="rounded-lg border border-slate-200 px-3 py-2 text-sm outline-none"
        >
          {RISK_OPTIONS.map((option) => (
            <option key={option.value} value={option.value}>
              {option.label}
            </option>
          ))}
        </select>
        <button
          type="button"
          onClick={() => void load(1)}
          className="rounded-lg bg-emerald-500 px-4 py-2 text-sm text-white hover:bg-emerald-600"
        >
          查询
        </button>
        <span className="text-xs text-slate-400">共 {total} 个会话</span>
      </div>

      {error && <p className="mb-3 rounded-lg bg-rose-50 px-3 py-2 text-sm text-rose-600">{error}</p>}

      <div className="overflow-hidden rounded-xl border border-slate-200 bg-white">
        <table className="w-full text-sm">
          <thead className="bg-slate-50 text-left text-xs text-slate-500">
            <tr>
              <th className="px-4 py-3">会话 ID</th>
              <th className="px-4 py-3">标题</th>
              <th className="px-4 py-3">用户</th>
              <th className="px-4 py-3">消息数</th>
              <th className="px-4 py-3">开始时间</th>
            </tr>
          </thead>
          <tbody>
            {sessions.map((session) => (
              <tr key={session.id} className="border-t border-slate-100">
                <td className="px-4 py-3 font-mono text-xs text-slate-400">{session.id}</td>
                <td className="px-4 py-3">{session.title || '未命名'}</td>
                <td className="px-4 py-3 text-slate-500">
                  {session.username}（{session.userId}）
                </td>
                <td className="px-4 py-3 text-slate-500">{session.messageCount}</td>
                <td className="px-4 py-3 text-slate-500">
                  {session.startedAt ? formatEpoch(session.startedAt) : '-'}
                </td>
              </tr>
            ))}
            {sessions.length === 0 && !loading && (
              <tr>
                <td colSpan={5} className="px-4 py-10 text-center text-xs text-slate-400">
                  没有匹配的会话
                </td>
              </tr>
            )}
          </tbody>
        </table>
      </div>

      <div className="mt-3 flex items-center justify-end gap-3 text-sm text-slate-500">
        <button
          type="button"
          disabled={pageNum <= 1}
          onClick={() => void load(pageNum - 1)}
          className="rounded border border-slate-200 px-3 py-1 disabled:opacity-40"
        >
          上一页
        </button>
        <span>
          {pageNum} / {totalPages}
        </span>
        <button
          type="button"
          disabled={pageNum >= totalPages}
          onClick={() => void load(pageNum + 1)}
          className="rounded border border-slate-200 px-3 py-1 disabled:opacity-40"
        >
          下一页
        </button>
      </div>
    </div>
  )
}
