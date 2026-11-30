import type { ApiResult } from '../types/api'

// 开发环境留空，走 vite proxy（同源 /api），免掉 CORS
export const API_BASE: string = import.meta.env.VITE_API_BASE ?? ''

const TOKEN_KEY = 'psy.token'

export const tokenStorage = {
  get: (): string | null => localStorage.getItem(TOKEN_KEY),
  set: (token: string): void => localStorage.setItem(TOKEN_KEY, token),
  clear: (): void => localStorage.removeItem(TOKEN_KEY),
}

// 后端统一返回 {code,msg,data}，200 才是成功
export class ApiError extends Error {
  constructor(
    public readonly code: string,
    message: string,
  ) {
    super(message)
    this.name = 'ApiError'
  }
}

export async function request<T>(path: string, init: RequestInit = {}): Promise<T> {
  const headers = new Headers(init.headers)
  headers.set('Content-Type', 'application/json')
  const token = tokenStorage.get()
  if (token) {
    headers.set('Authorization', `Bearer ${token}`)
  }

  const response = await fetch(`${API_BASE}${path}`, { ...init, headers })

  if (response.status === 401) {
    tokenStorage.clear()
    window.location.href = '/login'
    throw new ApiError('401', '登录已过期，请重新登录')
  }

  let body: ApiResult<T>
  try {
    body = (await response.json()) as ApiResult<T>
  } catch {
    throw new ApiError(String(response.status), `服务异常（${response.status}）`)
  }

  if (body.code !== '200') {
    throw new ApiError(body.code, body.msg || '请求失败')
  }
  return body.data
}
