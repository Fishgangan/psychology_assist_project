import { Component, type ErrorInfo, type ReactNode } from 'react'

interface Props {
  children: ReactNode
}

interface State {
  error: Error | null
}

// 任何页面组件抛错时兜底，避免整页白屏
export default class ErrorBoundary extends Component<Props, State> {
  state: State = { error: null }

  static getDerivedStateFromError(error: Error): State {
    return { error }
  }

  componentDidCatch(error: Error, info: ErrorInfo): void {
    console.error('页面渲染出错', error, info.componentStack)
  }

  render(): ReactNode {
    if (this.state.error) {
      return (
        <div className="flex h-screen flex-col items-center justify-center gap-3 px-6 text-center">
          <p className="text-lg text-slate-700">页面出了点问题</p>
          <p className="max-w-sm text-sm text-slate-400">{this.state.error.message}</p>
          <button
            type="button"
            className="rounded-lg bg-emerald-500 px-4 py-2 text-sm text-white"
            onClick={() => window.location.reload()}
          >
            刷新重试
          </button>
        </div>
      )
    }
    return this.props.children
  }
}
