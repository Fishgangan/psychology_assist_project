import { useEffect, useRef } from 'react'
import ReactMarkdown from 'react-markdown'
import Avatar from '../../components/Avatar'
import { useAuthStore } from '../../stores/auth'
import type { ChatMessage } from '../../types/api'

const ASSISTANT_NAME = '小鱼鱼'

interface Props {
  messages: ChatMessage[]
  draft: string
  streaming: boolean
}

export default function MessageList({ messages, draft, streaming }: Props) {
  const bottomRef = useRef<HTMLDivElement | null>(null)
  const user = useAuthStore((state) => state.user)
  const userName = user?.nickname || user?.username || '我'

  // 有新内容就滚到底部
  useEffect(() => {
    bottomRef.current?.scrollIntoView({ behavior: 'smooth', block: 'end' })
  }, [messages, draft])

  return (
    <div className="flex-1 overflow-y-auto px-6 py-4">
      {messages.length === 0 && !streaming && (
        <div className="mx-auto mt-16 max-w-md text-center text-sm text-slate-400">
          <p className="text-base text-slate-500">今天想聊点什么？</p>
          <p className="mt-2">可以直接说感觉、说事情，也可以只是叹口气。</p>
        </div>
      )}

      <div className="mx-auto flex max-w-3xl flex-col gap-4">
        {messages.map((message, index) => {
          const isUser = message.senderType === 1
          return (
            <div
              key={message.id ?? index}
              className={`flex items-start gap-2 ${isUser ? 'flex-row-reverse' : 'flex-row'}`}
            >
              <Avatar name={isUser ? userName : ASSISTANT_NAME} src={isUser ? user?.avatar : undefined} />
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
                    // AI 回复允许少量 Markdown（加粗、列表），用统一的小样式渲染
                    <div className="md-body">
                      <ReactMarkdown>{message.content}</ReactMarkdown>
                    </div>
                  )}
                  {isUser && message.emotionTag && (
                    <div className="mt-1 text-right text-[11px] text-emerald-50/80">{message.emotionTag}</div>
                  )}
                </div>
              </div>
            </div>
          )
        })}

        {streaming && (
          <div className="flex items-start gap-2">
            <Avatar name={ASSISTANT_NAME} />
            <div className="flex max-w-[76%] flex-col">
              <span className="mb-1 text-[11px] text-slate-400">{ASSISTANT_NAME}</span>
              <div className="whitespace-pre-wrap rounded-2xl rounded-tl-sm bg-white px-4 py-3 text-sm leading-relaxed text-slate-700 shadow-sm">
                {draft ? (
                  <span className="streaming-caret">{draft}</span>
                ) : (
                  <span className="text-slate-400">正在输入…</span>
                )}
              </div>
            </div>
          </div>
        )}

        <div ref={bottomRef} />
      </div>
    </div>
  )
}
