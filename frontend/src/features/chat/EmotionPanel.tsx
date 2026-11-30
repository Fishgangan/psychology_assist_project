import { formatEpoch } from '../../lib/format'
import type { SessionEmotion } from '../../types/api'

interface Props {
  emotion: SessionEmotion | null
  loading: boolean
}

const RISK_STYLE: Record<number, { label: string; className: string }> = {
  0: { label: '情绪稳定', className: 'bg-emerald-50 text-emerald-700' },
  1: { label: '需要关注', className: 'bg-amber-50 text-amber-700' },
  2: { label: '需要支持', className: 'bg-rose-50 text-rose-700' },
}

// 内容单独抽出来：桌面侧栏和手机弹层共用一份，避免两处各写一遍
export function EmotionContent({ emotion, loading }: Props) {
  const analysis = emotion?.analysis ?? null

  return (
    <div>
      <h3 className="text-sm font-medium text-slate-700">这段对话的状态</h3>
      <p className="mt-1 text-xs text-slate-400">帮你看见自己在哪些地方起起伏伏</p>

      {loading && <p className="mt-6 text-xs text-slate-400">读取中…</p>}

      {!loading && !analysis && (
        <p className="mt-6 text-xs text-slate-400">还没有分析结果，聊几句之后这里会有内容。</p>
      )}

      {!loading && analysis && (
        <div className="mt-4 space-y-4">
          <div className="rounded-xl bg-slate-50 px-3 py-3">
            <div className="flex items-center gap-2">
              <span className="text-xl">{analysis.icon ?? '🙂'}</span>
              <span className="text-sm font-medium text-slate-700">
                {analysis.label ?? '未标注'}
                {analysis.primaryEmotion && analysis.primaryEmotion !== analysis.label
                  ? ` · ${analysis.primaryEmotion}`
                  : ''}
              </span>
            </div>
            {typeof analysis.riskLevel === 'number' && (
              <span
                className={`mt-2 inline-block rounded-full px-2 py-0.5 text-[11px] ${
                  RISK_STYLE[analysis.riskLevel]?.className ?? 'bg-slate-100 text-slate-600'
                }`}
              >
                {analysis.riskDescription ?? RISK_STYLE[analysis.riskLevel]?.label ?? '未知'}
              </span>
            )}
            {emotion?.updatedAt && (
              <p className="mt-2 text-[11px] text-slate-400">更新于 {formatEpoch(emotion.updatedAt)}</p>
            )}
          </div>

          {analysis.keywords && analysis.keywords.length > 0 && (
            <div>
              <p className="text-xs text-slate-500">关键词</p>
              <div className="mt-1 flex flex-wrap gap-1">
                {analysis.keywords.map((keyword) => (
                  <span
                    key={keyword}
                    className="rounded-full bg-slate-100 px-2 py-0.5 text-[11px] text-slate-600"
                  >
                    {keyword}
                  </span>
                ))}
              </div>
            </div>
          )}

          {analysis.suggestion && (
            <div>
              <p className="text-xs text-slate-500">建议</p>
              <p className="mt-1 text-xs leading-relaxed text-slate-600">{analysis.suggestion}</p>
            </div>
          )}

          {analysis.improvementSuggestions && analysis.improvementSuggestions.length > 0 && (
            <div>
              <p className="text-xs text-slate-500">可以试试</p>
              <ul className="mt-1 list-disc space-y-1 pl-4 text-xs leading-relaxed text-slate-600">
                {analysis.improvementSuggestions.map((item) => (
                  <li key={item}>{item}</li>
                ))}
              </ul>
            </div>
          )}
        </div>
      )}
    </div>
  )
}

// 桌面端右侧固定栏；手机上用 ChatPage 里的弹层展示 EmotionContent
export default function EmotionPanel({ emotion, loading }: Props) {
  return (
    <aside className="hidden w-72 shrink-0 overflow-y-auto border-l border-slate-200 bg-white px-4 py-4 lg:block">
      <EmotionContent emotion={emotion} loading={loading} />
    </aside>
  )
}
