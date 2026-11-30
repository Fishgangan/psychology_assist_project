import { Navigate, Outlet } from 'react-router-dom'
import { useAuthStore } from '../stores/auth'

// 没有 token 直接踢回登录页，避免每个页面各写一遍判断
export function RequireAuth() {
  const token = useAuthStore((state) => state.token)
  if (!token) {
    return <Navigate to="/login" replace />
  }
  return <Outlet />
}
