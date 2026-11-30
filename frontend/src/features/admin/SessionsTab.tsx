import { useCallback, useEffect, useState } from 'react'
import { fetchSessionDetail, fetchSessions } from '../../api/admin'
import type { AdminSessionDetail, AdminSessionItem } from '../../api/admin'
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
  const [detail, setDetail] = useState<AdminSessionDetail | null>(null)

  const load = useCallback(
    async (page: number): Promise<void> => {
      setLoading(true)
      setError(null)
      try {
        const userId = userIdInput.trim() === '' ? undefined : Number(userIdInput.trim())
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
    [riskLevel, userIdInput],
  )

  useEffect(() => {
    void load(1)
  }, [load])

  const openDetail = async (id: number): Promise<void> => {
    try {
      setDetail(await fetchSessionDetail(id))
    } catch (err) {
      setError(err instanceof Error ? err.message : '加载失败')
    }
  }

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
              <th className="px-4 py-3">操作</th>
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
                <td className="px-4 py-3">
                  <button
                    type="button"
                    className="text-xs text-emerald-600 hover:underline"
                    onClick={() => void openDetail(session.id)}
                  >
                    查看消息
                  </button>
                </td>
              </tr>
            ))}
            {sessions.length === 0 && !loading && (
              <tr>
                <td colSpan={6} className="px-4 py-10 text-center text-xs text-slate-400">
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

      {detail && (
        <div className="fixed inset-0 z-20 flex items-center justify-center bg-slate-900/40 px-4">
          <div className="flex h-[80vh] w-full max-w-2xl flex-col rounded-2xl bg-white shadow-xl">
            <div className="flex items-center justify-between border-b border-slate-100 px-5 py-3">
              <div>
                <h3 className="text-sm font-medium text-slate-800">
                  会话 #{detail.session.id} · {detail.session.sessionTitle}
                </h3>
                <p className="text-xs text-slate-400">共 {detail.total} 条消息</p>
              </div>
              <button
                type="button"
                className="text-slate-400 hover:text-slate-600"
                onClick={() => setDetail(null)}
              >
                关闭
              </button>
            </div>
            <div className="flex-1 space-y-3 overflow-y-auto px-5 py-4">
              {detail.messages.map((message, index) => {
                const isUser = message.senderType === 1
                return (
                  <div key={message.id ?? index} className={`flex ${isUser ? 'justify-end' : 'justify-start'}`}>
                    <div
                      className={`max-w-[80%] whitespace-pre-wrap rounded-xl px-3 py-2 text-sm ${
                        isUser ? 'bg-emerald-500 text-white' : 'bg-slate-100 text-slate-700'
                      }`}
                    >
                      {message.content}
                    </div>
                  </div>
                )
              })}
            </div>
          </div>
        </div>
      )}
    </div>
  )
}
