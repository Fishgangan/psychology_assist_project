import { request } from './http'
import type { ChatMessage, UserDetail, UserInfo } from '../types/api'

export interface PageData<T> {
  records: T[]
  total: number
  pageNum: number
  pageSize: number
}

export interface AdminSessionItem {
  id: number
  userId: number
  username: string
  title: string
  startedAt: number
  messageCount: number
}

export interface StatsOverview {
  userCount: number
  sessionCount: number
  messageCount: number
  aiMessageCount: number
}

export interface RiskStats {
  total: number
  riskLevels: Record<string, number>
}

export interface AdminSessionDetail {
  session: {
    id: number
    userId: number
    sessionTitle: string
    startedAt?: string
    lastEmotionAnalysis?: string | null
  }
  messages: ChatMessage[]
  total: number
}

const buildQuery = (params: Record<string, string | number | undefined>): string => {
  const search = new URLSearchParams()
  Object.entries(params).forEach(([key, value]) => {
    if (value !== undefined && value !== '') search.set(key, String(value))
  })
  return search.toString()
}

export const fetchOverview = (): Promise<StatsOverview> =>
  request<StatsOverview>('/api/admin/stats/overview')

export const fetchRiskStats = (): Promise<RiskStats> => request<RiskStats>('/api/admin/stats/risk')

export const fetchUsers = (
  pageNum: number,
  pageSize: number,
  keyword = '',
  status?: number,
): Promise<PageData<UserInfo>> =>
  request<PageData<UserInfo>>(
    `/api/admin/users?${buildQuery({ pageNum, pageSize, keyword, status })}`,
  )

export const fetchUserDetail = (id: number): Promise<UserDetail> =>
  request<UserDetail>(`/api/admin/users/${id}`)

export const updateUserStatus = (id: number, status: number): Promise<string> =>
  request<string>(`/api/admin/users/${id}/status`, {
    method: 'PUT',
    body: JSON.stringify({ status }),
  })

export const resetUserPassword = (id: number): Promise<{ password: string; tip: string }> =>
  request<{ password: string; tip: string }>(`/api/admin/users/${id}/reset-password`, {
    method: 'POST',
  })

export const fetchSessions = (
  pageNum: number,
  pageSize: number,
  userId?: number,
  riskLevel?: number,
): Promise<PageData<AdminSessionItem>> =>
  request<PageData<AdminSessionItem>>(
    `/api/admin/sessions?${buildQuery({ pageNum, pageSize, userId, riskLevel })}`,
  )

export const fetchSessionDetail = (
  id: number,
  pageNum = 1,
  pageSize = 50,
): Promise<AdminSessionDetail> =>
  request<AdminSessionDetail>(
    `/api/admin/sessions/${id}?${buildQuery({ pageNum, pageSize })}`,
  )
