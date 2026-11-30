import { useState } from 'react'
import { formatEpoch } from '../../lib/format'
import type { SessionItem } from '../../types/api'

interface Props {
  sessions: SessionItem[]
  activeId: string | null
  onNew: () => void
  onSelect: (id: string) => void
  onDelete: (id: string) => void
  onRename: (id: string, title: string) => void
  // 桌面是固定栏（flex），手机是抽屉里的一份（flex + 固定宽度）
  className?: string
}

export default function SessionSidebar({
  sessions,
  activeId,
  onNew,
  onSelect,
  onDelete,
  onRename,
  className = 'flex',
}: Props) {
  const [editingId, setEditingId] = useState<string | null>(null)
  const [draft, setDraft] = useState('')
  const [keyword, setKeyword] = useState('')

  const beginEdit = (session: SessionItem): void => {
    setEditingId(session.sessionId)
    setDraft(session.sessionTitle ?? '')
  }

  const commitEdit = (): void => {
    if (!editingId) return
    const title = draft.trim()
    if (title) {
      onRename(editingId, title)
    }
    setEditingId(null)
  }

  const visibleSessions = keyword.trim()
    ? sessions.filter((session) => (session.sessionTitle ?? '').includes(keyword.trim()))
    : sessions

  return (
    <aside className={`w-64 shrink-0 flex-col border-r border-slate-200 bg-white ${className}`}>
      <div className="border-b border-slate-100 px-4 py-4">
        <div className="flex items-center gap-2">
          <img src="/xiaoyuyu.png" alt="小鱼鱼" className="h-8 w-8 shrink-0 rounded-full object-cover" />
          <div className="min-w-0">
            <div className="text-base font-semibold text-slate-800">心屿</div>
            <p className="truncate text-xs text-slate-400">小鱼鱼 · 心理支持助手</p>
          </div>
        </div>
        <button
          type="button"
          onClick={onNew}
          className="mt-3 w-full rounded-lg bg-emerald-500 py-2 text-sm text-white transition hover:bg-emerald-600"
        >
          + 新的对话
        </button>
        <input
          value={keyword}
          onChange={(event) => setKeyword(event.target.value)}
          placeholder="搜索对话"
          className="mt-2 w-full rounded-lg border border-slate-200 px-3 py-1.5 text-xs outline-none focus:border-emerald-400"
        />
      </div>

      <div className="flex-1 overflow-y-auto px-2 py-2">
        {visibleSessions.length === 0 && (
          <p className="px-2 py-6 text-center text-xs text-slate-400">
            {keyword ? '没有匹配的对话' : '还没有对话，从说一句开始吧'}
          </p>
        )}
        {visibleSessions.map((session) => {
          const active = session.sessionId === activeId
          const editing = editingId === session.sessionId
          return (
            <div
              key={session.sessionId}
              onClick={() => !editing && onSelect(session.sessionId)}
              className={`group mb-1 cursor-pointer rounded-lg px-3 py-2 transition ${
                active ? 'bg-emerald-50 text-emerald-700' : 'text-slate-600 hover:bg-slate-50'
              }`}
            >
              {editing ? (
                <input
                  autoFocus
                  value={draft}
                  onChange={(event) => setDraft(event.target.value)}
                  onBlur={commitEdit}
                  onClick={(event) => event.stopPropagation()}
                  onKeyDown={(event) => {
                    if (event.key === 'Enter') commitEdit()
                    if (event.key === 'Escape') setEditingId(null)
                  }}
                  className="w-full rounded border border-emerald-300 px-2 py-1 text-sm outline-none"
                />
              ) : (
                <div className="flex items-center justify-between gap-2">
                  <span className="truncate text-sm">{session.sessionTitle || '未命名对话'}</span>
                  <div className="hidden shrink-0 gap-2 group-hover:flex">
                    <button
                      type="button"
                      className="text-[11px] text-slate-400 hover:text-emerald-600"
                      onClick={(event) => {
                        event.stopPropagation()
                        beginEdit(session)
                      }}
                    >
                      改名
                    </button>
                    <button
                      type="button"
                      className="text-[11px] text-slate-400 hover:text-rose-500"
                      onClick={(event) => {
                        event.stopPropagation()
                        onDelete(session.sessionId)
                      }}
                    >
                      删除
                    </button>
                  </div>
                </div>
              )}
              <div className="mt-0.5 text-[11px] text-slate-400">
                {formatEpoch(session.startTime)} · {session.messageCount} 条
              </div>
            </div>
          )
        })}
      </div>

      {/* 危机资源常驻，别让用户在难受时还要去找 */}
      <div className="border-t border-slate-100 px-4 py-3 text-[11px] leading-relaxed text-slate-400">
        如果现在很难受，可以拨打
        <a href="tel:12356" className="mx-1 font-medium text-emerald-600">
          12356
        </a>
        全国心理援助热线
      </div>
    </aside>
  )
}
