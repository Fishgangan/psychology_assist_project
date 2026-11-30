import { create } from 'zustand'
import { tokenStorage } from '../api/http'
import type { UserInfo } from '../types/api'

const USER_KEY = 'psy.user'

interface AuthState {
  token: string | null
  user: UserInfo | null
  setAuth: (token: string, user: UserInfo) => void
  setUser: (user: UserInfo) => void
  clear: () => void
}

// token 与用户信息持久化，刷新页面不掉登录
export const useAuthStore = create<AuthState>((set) => ({
  token: tokenStorage.get(),
  user: JSON.parse(localStorage.getItem(USER_KEY) ?? 'null') as UserInfo | null,
  setAuth: (token, user) => {
    tokenStorage.set(token)
    localStorage.setItem(USER_KEY, JSON.stringify(user))
    set({ token, user })
  },
  setUser: (user) => {
    localStorage.setItem(USER_KEY, JSON.stringify(user))
    set({ user })
  },
  clear: () => {
    tokenStorage.clear()
    localStorage.removeItem(USER_KEY)
    set({ token: null, user: null })
  },
}))
