import { BrowserRouter, Navigate, Route, Routes } from 'react-router-dom'
import AdminPage from './features/admin/AdminPage'
import LoginPage from './features/auth/LoginPage'
import ChatPage from './features/chat/ChatPage'
import { RequireAdmin } from './router/RequireAdmin'
import { RequireAuth } from './router/RequireAuth'

export default function App() {
  return (
    <BrowserRouter>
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
    </BrowserRouter>
  )
}
