import { API_BASE, ApiError, request, tokenStorage } from './http'
import type { ApiResult, UserDetail } from '../types/api'

export const getCurrentUser = (): Promise<UserDetail> => request<UserDetail>('/api/user/current')

// 只传要改的字段，后端空字段不覆盖原值
export interface ProfilePayload {
  nickname?: string
  birthday?: string
  gender?: number
  avatar?: string
}

export const updateProfile = (payload: ProfilePayload): Promise<UserDetail> =>
  request<UserDetail>('/api/user/update', {
    method: 'POST',
    body: JSON.stringify(payload),
  })

export interface PasswordPayload {
  oldPassword: string
  newPassword: string
  confirmPassword: string
}

export const updatePassword = (payload: PasswordPayload): Promise<string> =>
  request<string>('/api/user/updatePassword', {
    method: 'POST',
    body: JSON.stringify(payload),
  })

// 必须调这个接口，token 才会进 Redis 黑名单；只清本地等于没登出
export const logout = (): Promise<string> => request<string>('/api/user/logout', { method: 'POST' })

// 上传头像：multipart 不能用 request()，它会把 Content-Type 写成 application/json
export async function uploadAvatar(file: File): Promise<string> {
  const token = tokenStorage.get()
  const form = new FormData()
  form.append('file', file)

  const response = await fetch(`${API_BASE}/api/user/avatar`, {
    method: 'POST',
    headers: token ? { Authorization: `Bearer ${token}` } : {},
    body: form,
  })
  const body = (await response.json()) as ApiResult<string>
  if (body.code !== '200') {
    throw new ApiError(body.code, body.msg || '上传失败')
  }
  return body.data
}
