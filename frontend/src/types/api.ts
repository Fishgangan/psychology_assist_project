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
  email?: string
  status?: number
  userType?: number
}

// /api/user/current、/api/user/update 返回的完整资料
export interface UserDetail extends UserInfo {
  phone?: string
  gender?: number
  birthday?: string
  createdAt?: string
  updatedAt?: string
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

export interface MessageSource {
  title: string
  source: string
  section: string
}

export interface ChatMessage {
  id?: number
  senderType: number // 1 用户 / 2 AI
  content: string
  emotionTag?: string | null
  createdAt?: string
  // 引用的知识出处（M7）：只有命中 RAG 的那一轮才有
  sources?: MessageSource[]
  // 仅前端临时态：流被中断时保留已生成的部分，刷新后不会再出现（后端不保存半截回复）
  interrupted?: boolean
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
