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

// 后端返回的会话情绪总结（11 字段的子集，只取前端用得到的）
export interface SessionEmotionAnalysis {
  icon?: string
  label?: string
  riskLevel?: number
  riskDescription?: string
  primaryEmotion?: string
  keywords?: string[]
  suggestion?: string
  improvementSuggestions?: string[]
  isNegative?: boolean
}

export interface SessionEmotion {
  analysis: SessionEmotionAnalysis | null
  updatedAt: number | null
}
