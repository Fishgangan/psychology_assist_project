import type { FormEvent } from 'react'

interface Props {
  value: string
  disabled: boolean
  onChange: (value: string) => void
  onSubmit: () => void
}

export default function Composer({ value, disabled, onChange, onSubmit }: Props) {
  const submit = (event: FormEvent): void => {
    event.preventDefault()
    onSubmit()
  }

  return (
    <form className="border-t border-slate-200 bg-white px-6 py-3" onSubmit={submit}>
      <div className="mx-auto flex max-w-3xl items-end gap-3">
        <textarea
          rows={2}
          value={value}
          disabled={disabled}
          placeholder="说点什么…（Enter 发送，Shift + Enter 换行）"
          className="min-h-[52px] flex-1 resize-none rounded-xl border border-slate-200 px-3 py-2 text-sm outline-none focus:border-emerald-400 disabled:bg-slate-50"
          onChange={(event) => onChange(event.target.value)}
          onKeyDown={(event) => {
            if (event.key === 'Enter' && !event.shiftKey) {
              event.preventDefault()
              onSubmit()
            }
          }}
        />
        <button
          type="submit"
          disabled={disabled || !value.trim()}
          className="h-[52px] rounded-xl bg-emerald-500 px-5 text-sm text-white transition hover:bg-emerald-600 disabled:opacity-50"
        >
          {disabled ? '生成中' : '发送'}
        </button>
      </div>
    </form>
  )
}
