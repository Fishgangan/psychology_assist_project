import { request } from './http'
import type { MessageList, SessionEmotion, SessionItem, SessionList } from '../types/api'

export const listSessions = (pageNum = 1, pageSize = 50): Promise<SessionList> =>
  request<SessionList>(`/api/psychological-chat/sessions?pageNum=${pageNum}&pageSize=${pageSize}`)

export const startSession = (
  initialMessage: string,
  sessionTitle = '',
): Promise<SessionItem> =>
  request<SessionItem>('/api/psychological-chat/session/start', {
    method: 'POST',
    body: JSON.stringify({ sessionTitle, initialMessage }),
  })

export const renameSession = (sessionId: string, title: string): Promise<string> =>
  request<string>(`/api/psychological-chat/sessions/${sessionId}`, {
    method: 'PUT',
    body: JSON.stringify({ title }),
  })

export const deleteSession = (sessionId: string): Promise<string> =>
  request<string>(`/api/psychological-chat/sessions/${sessionId}`, { method: 'DELETE' })

export const getSessionEmotion = (sessionId: string): Promise<SessionEmotion> =>
  request<SessionEmotion>(`/api/psychological-chat/sessions/${sessionId}/emotion`)

export const listMessages = (
  sessionId: string,
  pageNum = 1,
  pageSize = 100,
): Promise<MessageList> =>
  request<MessageList>(
    `/api/psychological-chat/session/${sessionId}/messages?pageNum=${pageNum}&pageSize=${pageSize}`,
  )
