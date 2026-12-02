import { useEffect, useRef, useState } from 'react'
import ReactMarkdown from 'react-markdown'
import Avatar from '../../components/Avatar'
import { useAuthStore } from '../../stores/auth'
import type { ChatMessage } from '../../types/api'

const ASSISTANT_NAME = '小鱼鱼'
const ASSISTANT_AVATAR = '/xiaoyuyu.png'

// 等待首个 token 的提示：准备阶段要 3~4 秒，给点反馈比空白好
function ThinkingIndicator() {
  const [seconds, setSeconds] = useState(0)

  useEffect(() => {
    const timer = window.setInterval(() => setSeconds((value) => value + 1), 1000)
    return () => window.clearInterval(timer)
  }, [])

  return (
    <div className="flex items-center gap-2 text-sm text-slate-400">
      <span>
        <span className="typing-dot" />
        <span className="typing-dot" />
        <span className="typing-dot" />
      </span>
      <span>小鱼鱼正在想{seconds >= 3 ? `… ${seconds}s` : '…'}</span>
    </div>
  )
}

interface Props {
  messages: ChatMessage[]
  draft: string
  streaming: boolean
  hasMore: boolean
  loadingMore: boolean
  canRegenerate: boolean
  onLoadMore: () => void
  onRegenerate: () => void
}

export default function MessageList({
  messages,
  draft,
  streaming,
  hasMore,
  loadingMore,
  canRegenerate,
  onLoadMore,
  onRegenerate,
}: Props) {
  const containerRef = useRef<HTMLDivElement | null>(null)
  const bottomRef = useRef<HTMLDivElement | null>(null)
  const atBottomRef = useRef(true)
  const [showJump, setShowJump] = useState(false)
  const user = useAuthStore((state) => state.user)
  const userName = user?.nickname || user?.username || '我'

  const scrollToBottom = (smooth = true): void => {
    bottomRef.current?.scrollIntoView({ behavior: smooth ? 'smooth' : 'auto', block: 'end' })
  }

  // 新消息只在用户本来就贴着底部时才自动滚；否则给个"回到底部"的提示
  useEffect(() => {
    if (atBottomRef.current) {
      // 流式输出时每个 token 都会走这里：用 smooth 会不断重启滚动动画，看着像"追不上"
      scrollToBottom(draft.length === 0)
    } else {
      setShowJump(true)
    }
  }, [messages, draft])

  const handleScroll = (): void => {
    const el = containerRef.current
    if (!el) return
    const distance = el.scrollHeight - el.scrollTop - el.clientHeight
    atBottomRef.current = distance < 120
    if (atBottomRef.current) setShowJump(false)
  }

  const copyMessage = (content: string): void => {
    navigator.clipboard.writeText(content).catch(() => undefined)
  }

  return (
    <div className="relative flex-1 overflow-hidden">
      <div ref={containerRef} className="h-full overflow-y-auto px-4 py-4 sm:px-6" onScroll={handleScroll}>
        {messages.length === 0 && !streaming && (
          <div className="mx-auto mt-16 max-w-md text-center text-sm text-slate-400">
            <p className="text-base text-slate-500">今天想聊点什么？</p>
            <p className="mt-2">可以直接说感觉、说事情，也可以只是叹口气。</p>
          </div>
        )}

        {hasMore && (
          <div className="mb-4 text-center">
            <button
              type="button"
              disabled={loadingMore}
              onClick={onLoadMore}
              className="rounded-full border border-slate-200 bg-white px-3 py-1 text-xs text-slate-500 hover:border-slate-300 disabled:opacity-50"
            >
              {loadingMore ? '加载中…' : '加载更早的消息'}
            </button>
          </div>
        )}

        <div className="mx-auto flex max-w-3xl flex-col gap-4">
          {messages.map((message, index) => {
            const isUser = message.senderType === 1
            const isLast = index === messages.length - 1
            return (
              <div
                key={message.id ?? index}
                className={`group flex items-start gap-2 ${isUser ? 'flex-row-reverse' : 'flex-row'}`}
              >
                <Avatar
                  name={isUser ? userName : ASSISTANT_NAME}
                  src={isUser ? user?.avatar : ASSISTANT_AVATAR}
                />
                <div className={`flex max-w-[76%] flex-col ${isUser ? 'items-end' : 'items-start'}`}>
                  <span className="mb-1 text-[11px] text-slate-400">{isUser ? userName : ASSISTANT_NAME}</span>
                  <div
                    className={`rounded-2xl px-4 py-3 text-sm leading-relaxed ${
                      isUser
                        ? 'rounded-tr-sm bg-emerald-500 text-white'
                        : 'rounded-tl-sm bg-white text-slate-700 shadow-sm'
                    }`}
                  >
                    {isUser ? (
                      <span className="whitespace-pre-wrap">{message.content}</span>
                    ) : (
                      <div className="md-body">
                        <ReactMarkdown>{message.content}</ReactMarkdown>
                      </div>
                    )}
                    {isUser && message.emotionTag && (
                      <div className="mt-1 text-right text-[11px] text-emerald-50/80">{message.emotionTag}</div>
                    )}
                  </div>

                  {message.interrupted && (
                    <span className="mt-1 text-[11px] text-amber-600">
                      回复被中断，可点下方「重新生成」再试一次
                    </span>
                  )}

                  {/* 引用溯源：只显示标题与章节，不展示原文片段（避免被当成诊断依据） */}
                  {!isUser && message.sources && message.sources.length > 0 && (
                    <div className="mt-2 space-y-0.5 border-t border-slate-100 pt-2 text-[11px] text-slate-400">
                      <span className="text-slate-500">参考</span>
                      {message.sources.map((item, index) => (
                        <div key={`${item.source}-${index}`}>
                          [{index + 1}] {item.title}
                          {item.section ? ` · ${item.section}` : ''}
                        </div>
                      ))}
                    </div>
                  )}

                  {/* 操作只在悬停时出现，避免界面太吵 */}
                  <div className="mt-1 flex gap-3 text-[11px] text-slate-400 opacity-0 transition group-hover:opacity-100">
                    {!isUser && (
                      <button type="button" className="hover:text-emerald-600" onClick={() => copyMessage(message.content)}>
                        复制
                      </button>
                    )}
                    {!isUser && isLast && canRegenerate && !streaming && (
                      <button type="button" className="hover:text-emerald-600" onClick={onRegenerate}>
                        重新生成
                      </button>
                    )}
                  </div>
                </div>
              </div>
            )
          })}

          {streaming && (
            <div className="flex items-start gap-2">
              <Avatar name={ASSISTANT_NAME} src={ASSISTANT_AVATAR} />
              <div className="flex max-w-[76%] flex-col">
                <span className="mb-1 text-[11px] text-slate-400">{ASSISTANT_NAME}</span>
                <div className="whitespace-pre-wrap rounded-2xl rounded-tl-sm bg-white px-4 py-3 text-sm leading-relaxed text-slate-700 shadow-sm">
                  {draft ? (
                    <span className="streaming-caret">{draft}</span>
                  ) : (
                    <ThinkingIndicator />
                  )}
                </div>
              </div>
            </div>
          )}

          <div ref={bottomRef} />
        </div>
      </div>

      {showJump && (
        <button
          type="button"
          onClick={() => {
            scrollToBottom()
            setShowJump(false)
          }}
          className="absolute bottom-4 left-1/2 -translate-x-1/2 rounded-full bg-white px-3 py-1 text-xs text-slate-500 shadow-md ring-1 ring-slate-200"
        >
          回到底部 ↓
        </button>
      )}
    </div>
  )
}
