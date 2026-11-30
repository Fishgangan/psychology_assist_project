import { request } from './http'
import type { LoginResult, UserInfo } from '../types/api'

export const login = (username: string, password: string): Promise<LoginResult> =>
  request<LoginResult>('/api/user/login', {
    method: 'POST',
    body: JSON.stringify({ username, password }),
  })

export interface RegisterPayload {
  username: string
  email: string
  password: string
  confirmPassword: string
  nickname?: string
  phone?: string
  birthday?: string
  gender?: number
}

export const register = (payload: RegisterPayload): Promise<UserInfo> =>
  request<UserInfo>('/api/user/add', {
    method: 'POST',
    body: JSON.stringify(payload),
  })
