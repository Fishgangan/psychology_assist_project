import { useState } from 'react'

const KEY = 'psy.welcomeSeen'

interface Props {
  onClose: () => void
}

// 首次进入的引导：说清楚"能聊什么"和"数据怎么用"，心理产品尤其需要
export default function WelcomeModal({ onClose }: Props) {
  const [checked, setChecked] = useState(false)

  const close = (): void => {
    localStorage.setItem(KEY, '1')
    onClose()
  }

  return (
    <div className="fixed inset-0 z-40 flex items-center justify-center bg-slate-900/40 px-4">
      <div className="w-full max-w-md rounded-2xl bg-white p-6">
        <div className="flex items-center gap-3">
          <img src="/xiaoyuyu.png" alt="小鱼鱼" className="h-12 w-12 rounded-full object-cover" />
          <div>
            <h3 className="text-base font-medium text-slate-800">我是小鱼鱼</h3>
            <p className="text-xs text-slate-400">一个可以慢慢说话的地方</p>
          </div>
        </div>

        <ul className="mt-4 space-y-2 text-sm leading-relaxed text-slate-600">
          <li>· 想说什么都可以：情绪、事情、废话，或者只是叹口气。</li>
          <li>· 我不会给你下诊断、开药，需要时会把专业求助渠道给你。</li>
          <li>· 对话会存在你自己的账号里，只有你能看到（管理员仅能在极少数安全场景下处理）。</li>
          <li>· 如果你现在很难受，随时可以拨打 <span className="font-medium text-emerald-700">12356</span>。</li>
        </ul>

        <label className="mt-4 flex items-start gap-2 text-xs text-slate-500">
          <input
            type="checkbox"
            checked={checked}
            onChange={(event) => setChecked(event.target.checked)}
            className="mt-0.5"
          />
          我知道了，这只是 AI，不能替代专业帮助
        </label>

        <button
          type="button"
          disabled={!checked}
          onClick={close}
          className="mt-4 w-full rounded-lg bg-emerald-500 py-2 text-sm text-white hover:bg-emerald-600 disabled:opacity-50"
        >
          开始聊天
        </button>
      </div>
    </div>
  )
}

export const shouldShowWelcome = (): boolean => localStorage.getItem(KEY) !== '1'
