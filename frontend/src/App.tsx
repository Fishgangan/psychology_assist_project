import { lazy, Suspense } from 'react'
import { BrowserRouter, Navigate, Route, Routes } from 'react-router-dom'
import ErrorBoundary from './components/ErrorBoundary'
import { RequireAdmin } from './router/RequireAdmin'
import { RequireAuth } from './router/RequireAuth'

// 路由级懒加载：首屏只加载登录页，聊天和管理端按需拉取
const LoginPage = lazy(() => import('./features/auth/LoginPage'))
const ChatPage = lazy(() => import('./features/chat/ChatPage'))
const AdminPage = lazy(() => import('./features/admin/AdminPage'))

const Loading = () => (
  <div className="flex h-screen items-center justify-center text-sm text-slate-400">加载中…</div>
)

export default function App() {
  return (
    <ErrorBoundary>
      <BrowserRouter>
        <Suspense fallback={<Loading />}>
          <Routes>
            <Route path="/login" element={<LoginPage />} />
            <Route element={<RequireAuth />}>
              <Route path="/chat" element={<ChatPage />} />
              <Route path="/chat/:sessionId" element={<ChatPage />} />
              <Route element={<RequireAdmin />}>
                <Route path="/admin" element={<AdminPage />} />
              </Route>
            </Route>
            <Route path="*" element={<Navigate to="/chat" replace />} />
          </Routes>
        </Suspense>
      </BrowserRouter>
    </ErrorBoundary>
  )
}
