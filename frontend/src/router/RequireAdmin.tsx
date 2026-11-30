import { Navigate, Outlet } from 'react-router-dom'
import { useAuthStore } from '../stores/auth'

// 管理端只认 userType = 2，别把入口露给普通用户
export function RequireAdmin() {
  const token = useAuthStore((state) => state.token)
  const user = useAuthStore((state) => state.user)

  if (!token) {
    return <Navigate to="/login" replace />
  }
  if (user?.userType !== 2) {
    return (
      <div className="flex h-screen items-center justify-center text-sm text-slate-500">
        这个页面只对管理员开放
      </div>
    )
  }
  return <Outlet />
}
