import { useEffect, useRef, type FormEvent } from 'react'

interface Props {
  value: string
  disabled: boolean
  onChange: (value: string) => void
  onSubmit: () => void
}

export default function Composer({ value, disabled, onChange, onSubmit }: Props) {
  const textareaRef = useRef<HTMLTextAreaElement | null>(null)

  // 随内容自动增高，超过 160px 内部滚动
  useEffect(() => {
    const el = textareaRef.current
    if (!el) return
    el.style.height = 'auto'
    el.style.height = `${Math.min(el.scrollHeight, 160)}px`
  }, [value])

  const submit = (event: FormEvent): void => {
    event.preventDefault()
    onSubmit()
  }

  return (
    <form className="border-t border-slate-200 bg-white px-4 py-3 sm:px-6" onSubmit={submit}>
      <div className="mx-auto flex max-w-3xl items-end gap-2 sm:gap-3">
        <textarea
          ref={textareaRef}
          rows={1}
          value={value}
          disabled={disabled}
          placeholder="说点什么…（Enter 发送，Shift + Enter 换行）"
          className="max-h-40 min-h-[44px] flex-1 resize-none rounded-xl border border-slate-200 px-3 py-2.5 text-sm outline-none focus:border-emerald-400 disabled:bg-slate-50"
          onChange={(event) => onChange(event.target.value)}
          onKeyDown={(event) => {
            // 输入法组合中（拼音还没上屏）按 Enter 是选词，不能当成发送
            if (event.nativeEvent.isComposing) return
            if (event.key === 'Enter' && !event.shiftKey) {
              event.preventDefault()
              onSubmit()
            }
          }}
        />
        <button
          type="submit"
          disabled={disabled || !value.trim()}
          className="h-[44px] shrink-0 rounded-xl bg-emerald-500 px-4 text-sm text-white transition hover:bg-emerald-600 disabled:opacity-50 sm:px-5"
        >
          {disabled ? '生成中' : '发送'}
        </button>
      </div>
    </form>
  )
}
