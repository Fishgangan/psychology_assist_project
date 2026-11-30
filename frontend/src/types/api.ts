export interface ApiResult<T> {
  code: string
  msg: string
  data: T
}

export interface UserInfo {
  id: number
  username: string
  nickname?: string
  avatar?: string
  userType?: number
}

export interface LoginResult {
  token: string
  roleType?: string
  userInfo: UserInfo
}

export interface SessionItem {
  sessionId: string
  sessionTitle: string
  startTime: number
  messageCount: number
  status?: string
}

export interface SessionList {
  sessions: SessionItem[]
  total: number
}

export interface ChatMessage {
  id?: number
  senderType: number // 1 用户 / 2 AI
  content: string
  emotionTag?: string | null
  createdAt?: string
}

export interface MessageList {
  messages: ChatMessage[]
  total: number
}
