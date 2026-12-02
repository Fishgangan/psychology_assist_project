import { useCallback, useEffect, useRef, useState } from 'react'
import { useNavigate, useParams, Link } from 'react-router-dom'
import {
  deleteSession,
  getSessionEmotion,
  listMessages,
  listSessions,
  renameSession,
  startSession,
} from '../../api/sessions'
import { streamChat } from '../../api/sse'
import { getCurrentUser, logout } from '../../api/user'
import { useAuthStore } from '../../stores/auth'
import type { ChatMessage, MessageSource, SessionEmotion, SessionItem } from '../../types/api'
import Composer from './Composer'
import EmotionPanel, { EmotionContent } from './EmotionPanel'
import MessageList from './MessageList'
import SessionSidebar from './SessionSidebar'
import SettingsModal from '../settings/SettingsModal'
import WelcomeModal, { shouldShowWelcome } from '../onboarding/WelcomeModal'

const toMessage = (error: unknown): string => (error instanceof Error ? error.message : '操作失败')

// 后端消息是升序分页（第 1 页最旧），所以首屏要直接取最后一页
const PAGE_SIZE = 50

const draftKey = (id?: string): string => `psy.draft:${id ?? 'new'}`

export default function ChatPage() {
  const { sessionId } = useParams<{ sessionId: string }>()
  const navigate = useNavigate()
  const user = useAuthStore((state) => state.user)
  const setUser = useAuthStore((state) => state.setUser)
  const clearAuth = useAuthStore((state) => state.clear)
  const [settingsOpen, setSettingsOpen] = useState(false)
  const [emotionOpen, setEmotionOpen] = useState(false)
  const [sidebarOpen, setSidebarOpen] = useState(false)

  const [sessions, setSessions] = useState<SessionItem[]>([])
  const [messages, setMessages] = useState<ChatMessage[]>([])
  const [emotion, setEmotion] = useState<SessionEmotion | null>(null)
  const [emotionLoading, setEmotionLoading] = useState(false)
  const [input, setInput] = useState('')
  const [draft, setDraft] = useState('')
  const [streaming, setStreaming] = useState(false)
  const [error, setError] = useState<string | null>(null)
  const [messagePage, setMessagePage] = useState(1)
  const [hasMore, setHasMore] = useState(false)
  const [loadingMore, setLoadingMore] = useState(false)
  const [showWelcome, setShowWelcome] = useState(shouldShowWelcome)

  const abortRef = useRef<(() => void) | null>(null)
  // 记录当前 messages 属于哪个会话：新建会话后紧接着 navigate，避免 effect 把刚插进去的消息又覆盖掉
  const loadedForRef = useRef<string | null>(null)
  // 失败时用来重试上一次的请求
  const lastSentRef = useRef<{ sessionId: string; text: string } | null>(null)
  // 轮询回调里拿最新的会话 id，避免闭包拿到旧值
  const currentIdRef = useRef<string | null>(null)
  // 情绪轮询的定时器：离开页面要清掉，否则会对着已卸载的组件继续发请求
  const pollTimerRef = useRef<number | null>(null)

  const refreshSessions = useCallback(async (): Promise<void> => {
    try {
      const data = await listSessions()
      setSessions(data.sessions)
    } catch (err) {
      setError(toMessage(err))
    }
  }, [])

  const loadEmotion = useCallback(async (id: string): Promise<void> => {
    setEmotionLoading(true)
    try {
      setEmotion(await getSessionEmotion(id))
    } catch {
      // 情绪接口失败不影响聊天，静默处理
    } finally {
      setEmotionLoading(false)
    }
  }, [])

  useEffect(() => {
    void refreshSessions()
  }, [refreshSessions])

  // 后端消息升序分页：先探一次总条数，再取最后一页，首屏才会是最新消息
  const fetchLatestPage = useCallback(
    async (id: string): Promise<{ messages: ChatMessage[]; page: number; hasMore: boolean }> => {
      const probe = await listMessages(id, 1, PAGE_SIZE)
      const lastPage = Math.max(1, Math.ceil(probe.total / PAGE_SIZE))
      const data = lastPage === 1 ? probe : await listMessages(id, lastPage, PAGE_SIZE)
      return { messages: data.messages, page: lastPage, hasMore: lastPage > 1 }
    },
    [],
  )

  // 切换会话时重新拉历史消息；同一会话不重复拉
  useEffect(() => {
    currentIdRef.current = sessionId ?? null
    if (!sessionId) {
      loadedForRef.current = null
      setMessages([])
      setEmotion(null)
      setHasMore(false)
      return
    }
    if (loadedForRef.current === sessionId) {
      return
    }
    loadedForRef.current = sessionId
    let alive = true
    fetchLatestPage(sessionId)
      .then((data) => {
        if (!alive) return
        setMessages(data.messages)
        setMessagePage(data.page)
        setHasMore(data.hasMore)
      })
      .catch((err) => {
        if (alive) setError(toMessage(err))
      })
    void loadEmotion(sessionId)
    return () => {
      alive = false
    }
  }, [sessionId, loadEmotion, fetchLatestPage])

  // 草稿按会话存，切来切去不丢
  useEffect(() => {
    setInput(localStorage.getItem(draftKey(sessionId)) ?? '')
  }, [sessionId])

  const updateInput = (value: string): void => {
    setInput(value)
    localStorage.setItem(draftKey(sessionId), value)
  }

  // 离开页面时断开流
  useEffect(() => () => abortRef.current?.(), [])

  // 拉一次消息，用服务端数据替换本地（情绪标签是流结束后才写进 user 消息的）。
  // 只有服务端条数不少于本地时才替换，避免把刚追加的 AI 气泡冲掉。
  // sources 不落库（只在流式响应里存在），替换时按「类型 + 内容」把本地出处补回去，
  // 否则轮询一次「参考」就消失了。
  const refreshMessages = useCallback(
    async (id: string): Promise<void> => {
      try {
        const data = await fetchLatestPage(id)
        setMessages((prev) => {
          if (data.messages.length < prev.length) {
            return prev
          }
          const sourcesByContent = new Map<string, MessageSource[]>()
          for (const message of prev) {
            if (message.sources?.length) {
              sourcesByContent.set(`${message.senderType}|${message.content}`, message.sources)
            }
          }
          return data.messages.map((message) => {
            const sources = sourcesByContent.get(`${message.senderType}|${message.content}`)
            return sources ? { ...message, sources } : message
          })
        })
        setMessagePage(data.page)
        setHasMore(data.hasMore)
      } catch {
        // 静默失败：拉不到就保留本地
      }
    },
    [fetchLatestPage],
  )

  // 向上翻：取上一页并插到前面
  const loadMore = useCallback(async (): Promise<void> => {
    if (!sessionId || loadingMore || messagePage <= 1) return
    setLoadingMore(true)
    try {
      const data = await listMessages(sessionId, messagePage - 1, PAGE_SIZE)
      setMessages((prev) => [...data.messages, ...prev])
      const nextPage = messagePage - 1
      setMessagePage(nextPage)
      setHasMore(nextPage > 1)
    } catch (err) {
      setError(toMessage(err))
    } finally {
      setLoadingMore(false)
    }
  }, [sessionId, loadingMore, messagePage])

  // 轮询会话情绪：服务端分析是异步的，早取会拿到旧值
  const pollEmotion = useCallback(
    (id: string): void => {
      let attempt = 0
      const tick = (): void => {
        attempt += 1
        // 用户已经切走会话就不用再刷
        if (currentIdRef.current !== id) return
        void loadEmotion(id)
        void refreshMessages(id)
        if (attempt < 3) {
          pollTimerRef.current = window.setTimeout(tick, 2000)
        }
      }
      pollTimerRef.current = window.setTimeout(tick, 1500)
    },
    [loadEmotion, refreshMessages],
  )

  // 卸载时清掉轮询定时器
  useEffect(
    () => () => {
      if (pollTimerRef.current) {
        window.clearTimeout(pollTimerRef.current)
      }
    },
    [],
  )

  const runStream = useCallback(
    (targetId: string, text: string, regenerate = false): void => {
      lastSentRef.current = { sessionId: targetId, text }
      setStreaming(true)
      setError(null)
      setDraft('')
      let buffer = ''
      // sources 在流结束前单独到达，先暂存，追加消息时一起带上
      let sources: MessageSource[] | undefined

      abortRef.current = streamChat(
        targetId,
        text,
        {
          onDelta: (delta) => {
            buffer += delta
            setDraft(buffer)
          },
          onSources: (list) => {
            sources = list
          },
          onDone: () => {
            setStreaming(false)
            setDraft('')
            if (buffer) {
              setMessages((prev) => [...prev, { senderType: 2, content: buffer, sources }])
            }
            void refreshSessions()
            // 情绪分析在服务端异步跑（两次模型调用），1.5s 常常还没写完，
            // 所以隔 2s 再取，最多取 3 次，拿到就停
            pollEmotion(targetId)
          },
          onError: (err) => {
            setStreaming(false)
            setDraft('')
            setError(err.message)
            if (buffer) {
              // 半截内容只留在前端：后端断连不落库，刷新后自然消失，和"不留半截"的约定一致
              setMessages((prev) => [...prev, { senderType: 2, content: buffer, sources, interrupted: true }])
            }
          },
        },
        { regenerate },
      )
    },
    [loadEmotion, pollEmotion, refreshSessions],
  )

  const send = async (): Promise<void> => {
    const text = input.trim()
    if (!text || streaming) return

    setInput('')
    localStorage.removeItem(draftKey(sessionId))
    setError(null)

    let targetId = sessionId
    try {
      if (!targetId) {
        // 新会话：后端会把第一句话存成第一条消息，随后用同一句发起流式请求（不会重复落库）
        // 标题用第一句自动生成，比默认的"AI助手 - 时间"好认
        const title = text.replace(/\s+/g, ' ').trim().slice(0, 20)
        const created = await startSession(text, title)
        targetId = created.sessionId
        // 先把 "已加载" 标记打上，navigate 触发的 effect 就不会再拉一次、覆盖本地消息
        loadedForRef.current = targetId
        setMessages([{ senderType: 1, content: text }])
        navigate(`/chat/${targetId}`, { replace: true })
        void refreshSessions()
      } else {
        setMessages((prev) => [...prev, { senderType: 1, content: text }])
      }
    } catch (err) {
      setError(toMessage(err))
      return
    }

    runStream(targetId, text)
  }

  const retry = (): void => {
    const last = lastSentRef.current
    if (!last || streaming) return
    runStream(last.sessionId, last.text)
  }

  // 重新生成：本地先移除最后一条 AI 回复（立刻有反馈），后端按 regenerate 撤销上一轮
  const regenerate = (): void => {
    if (streaming || !sessionId) return
    const lastUser = [...messages].reverse().find((item) => item.senderType === 1)
    if (!lastUser) return
    setMessages((prev) => {
      const copy = [...prev]
      for (let i = copy.length - 1; i >= 0; i -= 1) {
        if (copy[i].senderType === 2) {
          copy.splice(i, 1)
          break
        }
      }
      return copy
    })
    runStream(sessionId, lastUser.content, true)
  }

  const startNewChat = (): void => {
    abortRef.current?.()
    loadedForRef.current = null
    lastSentRef.current = null
    setMessages([])
    setDraft('')
    setInput('')
    setStreaming(false)
    setEmotion(null)
    navigate('/chat')
  }

  const removeSession = async (id: string): Promise<void> => {
    try {
      await deleteSession(id)
      if (id === sessionId) {
        startNewChat()
      }
      void refreshSessions()
    } catch (err) {
      setError(toMessage(err))
    }
  }

  const rename = async (id: string, title: string): Promise<void> => {
    try {
      await renameSession(id, title)
      void refreshSessions()
    } catch (err) {
      setError(toMessage(err))
    }
  }

  return (
    <div className="flex h-screen bg-slate-50">
      <SessionSidebar
        className="hidden md:flex"
        sessions={sessions}
        activeId={sessionId ?? null}
        onNew={startNewChat}
        onSelect={(id) => navigate(`/chat/${id}`)}
        onDelete={removeSession}
        onRename={rename}
      />

      {/* 手机：左侧会话列表改成抽屉 */}
      {sidebarOpen && (
        <div
          className="fixed inset-0 z-30 flex bg-slate-900/40 md:hidden"
          onClick={() => setSidebarOpen(false)}
        >
          <div className="flex" onClick={(event) => event.stopPropagation()}>
            <SessionSidebar
              className="flex h-full w-72"
              sessions={sessions}
              activeId={sessionId ?? null}
              onNew={() => {
                startNewChat()
                setSidebarOpen(false)
              }}
              onSelect={(id) => {
                navigate(`/chat/${id}`)
                setSidebarOpen(false)
              }}
              onDelete={removeSession}
              onRename={rename}
            />
          </div>
        </div>
      )}

      <main className="flex min-w-0 flex-1 flex-col">
        <header className="flex items-center justify-between border-b border-slate-200 bg-white px-6 py-3">
          <div className="flex min-w-0 items-center gap-2">
            <button
              type="button"
              className="rounded-lg border border-slate-200 px-2 py-1 text-sm md:hidden"
              onClick={() => setSidebarOpen(true)}
            >
              ☰
            </button>
            <div className="min-w-0">
              <h2 className="truncate text-sm font-medium text-slate-700">
                {sessionId ? sessions.find((item) => item.sessionId === sessionId)?.sessionTitle ?? '对话' : '新的对话'}
              </h2>
              <p className="truncate text-xs text-slate-400">你说的每一句都会被认真对待</p>
            </div>
          </div>
          <div className="flex shrink-0 items-center gap-2 text-sm text-slate-500 sm:gap-3">
            <span className="hidden sm:inline">{user?.nickname || user?.username}</span>
            <button
              type="button"
              className="rounded-lg border border-slate-200 px-3 py-1 hover:border-slate-300 lg:hidden"
              onClick={() => setEmotionOpen(true)}
            >
              情绪
            </button>
            <button
              type="button"
              className="rounded-lg border border-slate-200 px-3 py-1 hover:border-slate-300"
              onClick={() => setSettingsOpen(true)}
            >
              设置
            </button>
            {user?.userType === 2 && (
              <Link to="/admin" className="rounded-lg border border-slate-200 px-3 py-1 hover:border-slate-300">
                管理
              </Link>
            )}
            <button
              type="button"
              className="rounded-lg border border-slate-200 px-3 py-1 hover:border-slate-300"
              onClick={() => {
                // 先通知后端把 token 拉黑，再清本地；接口失败也要退出
                logout()
                  .catch(() => undefined)
                  .finally(() => {
                    clearAuth()
                    navigate('/login', { replace: true })
                  })
              }}
            >
              退出
            </button>
          </div>
        </header>

        {error && (
          <div className="mx-6 mt-3 flex items-center justify-between gap-3 rounded-lg bg-rose-50 px-3 py-2 text-sm text-rose-600">
            <span className="truncate">{error}</span>
            <span className="flex shrink-0 gap-2">
              {lastSentRef.current && (
                <button
                  type="button"
                  onClick={retry}
                  className="rounded border border-rose-200 px-2 py-0.5 hover:bg-rose-100"
                >
                  重试
                </button>
              )}
              <button
                type="button"
                onClick={() => setError(null)}
                className="text-rose-400 hover:text-rose-600"
              >
                关闭
              </button>
            </span>
          </div>
        )}

        <MessageList
          messages={messages}
          draft={draft}
          streaming={streaming}
          hasMore={hasMore}
          loadingMore={loadingMore}
          canRegenerate={Boolean(sessionId) && messages.some((item) => item.senderType === 1)}
          onLoadMore={() => void loadMore()}
          onRegenerate={regenerate}
        />
        <Composer value={input} onChange={updateInput} onSubmit={send} disabled={streaming} />
      </main>

      <EmotionPanel emotion={emotion} loading={emotionLoading} />

      {/* 手机/窄屏：情绪栏收进底部弹层 */}
      {emotionOpen && (
        <div
          className="fixed inset-0 z-30 flex items-end bg-slate-900/40 lg:hidden"
          onClick={() => setEmotionOpen(false)}
        >
          <div
            className="max-h-[70vh] w-full overflow-y-auto rounded-t-2xl bg-white px-4 py-4"
            onClick={(event) => event.stopPropagation()}
          >
            <div className="mb-2 flex justify-end">
              <button
                type="button"
                className="text-sm text-slate-400 hover:text-slate-600"
                onClick={() => setEmotionOpen(false)}
              >
                关闭
              </button>
            </div>
            <EmotionContent emotion={emotion} loading={emotionLoading} />
          </div>
        </div>
      )}

      {showWelcome && <WelcomeModal onClose={() => setShowWelcome(false)} />}

      <SettingsModal
        open={settingsOpen}
        onClose={() => setSettingsOpen(false)}
        onUpdated={() => {
          // 改完昵称立刻刷新右上角显示
          getCurrentUser()
            .then((detail) => setUser(detail))
            .catch(() => undefined)
        }}
      />
    </div>
  )
}
