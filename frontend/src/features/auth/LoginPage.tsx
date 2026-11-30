import { useState, type FormEvent } from 'react'
import { useNavigate } from 'react-router-dom'
import { login, register } from '../../api/auth'
import { GENDER_OPTIONS } from '../../lib/gender'
import { useAuthStore } from '../../stores/auth'

type Mode = 'login' | 'register'

export default function LoginPage() {
  const navigate = useNavigate()
  const setAuth = useAuthStore((state) => state.setAuth)

  const [mode, setMode] = useState<Mode>('login')
  const [username, setUsername] = useState('')
  const [email, setEmail] = useState('')
  const [password, setPassword] = useState('')
  const [confirmPassword, setConfirmPassword] = useState('')
  const [nickname, setNickname] = useState('')
  const [phone, setPhone] = useState('')
  const [birthday, setBirthday] = useState('')
  const [gender, setGender] = useState('')
  const [error, setError] = useState<string | null>(null)
  const [loading, setLoading] = useState(false)

  const submit = async (event: FormEvent): Promise<void> => {
    event.preventDefault()
    setError(null)
    setLoading(true)
    try {
      if (mode === 'login') {
        const result = await login(username.trim(), password)
        setAuth(result.token, result.userInfo)
        navigate('/chat', { replace: true })
      } else {
        if (password !== confirmPassword) {
          throw new Error('两次输入的密码不一致')
        }
        if (phone && !/^1[3-9]\d{9}$/.test(phone)) {
          throw new Error('手机号格式不对')
        }
        // 选填字段不填就不传：后端 @Pattern 对空串会判失败
        await register({
          username: username.trim(),
          email: email.trim(),
          password,
          confirmPassword,
          ...(nickname.trim() ? { nickname: nickname.trim() } : {}),
          ...(phone ? { phone } : {}),
          ...(birthday ? { birthday } : {}),
          ...(gender ? { gender: Number(gender) } : {}),
        })
        const result = await login(username.trim(), password)
        setAuth(result.token, result.userInfo)
        navigate('/chat', { replace: true })
      }
    } catch (err) {
      setError(err instanceof Error ? err.message : '操作失败')
    } finally {
      setLoading(false)
    }
  }

  return (
    <div className="flex min-h-screen items-center justify-center bg-gradient-to-br from-emerald-50 to-sky-50 px-4">
      <div className="w-full max-w-sm rounded-2xl bg-white p-8 shadow-xl shadow-emerald-100/60">
        <h1 className="text-xl font-semibold text-slate-800">心屿</h1>
        <p className="mt-1 text-sm text-slate-500">小鱼鱼在等你，慢慢说就好</p>

        <form className="mt-6 space-y-4" onSubmit={submit}>
          <label className="block text-sm text-slate-600">
            用户名
            <input
              className="mt-1 w-full rounded-lg border border-slate-200 px-3 py-2 outline-none focus:border-emerald-400"
              value={username}
              onChange={(event) => setUsername(event.target.value)}
              autoComplete="username"
              required
            />
          </label>

          {mode === 'register' && (
            <label className="block text-sm text-slate-600">
              邮箱
              <input
                type="email"
                className="mt-1 w-full rounded-lg border border-slate-200 px-3 py-2 outline-none focus:border-emerald-400"
                value={email}
                onChange={(event) => setEmail(event.target.value)}
                required
              />
            </label>
          )}

          {mode === 'register' && (
            <>
              <label className="block text-sm text-slate-600">
                昵称（选填）                <input
                  className="mt-1 w-full rounded-lg border border-slate-200 px-3 py-2 outline-none focus:border-emerald-400"
                  value={nickname}
                  maxLength={50}
                  onChange={(event) => setNickname(event.target.value)}
                  placeholder="只用于显示，不会告诉 AI"
                />
              </label>

              <label className="block text-sm text-slate-600">
                手机号（选填）
                <input
                  className="mt-1 w-full rounded-lg border border-slate-200 px-3 py-2 outline-none focus:border-emerald-400"
                  value={phone}
                  maxLength={11}
                  onChange={(event) => setPhone(event.target.value.replace(/\D/g, ''))}
                  placeholder="11 位手机号"
                />
              </label>

              <label className="block text-sm text-slate-600">
                生日（选填）
                <input
                  type="date"
                  className="mt-1 w-full rounded-lg border border-slate-200 px-3 py-2 outline-none focus:border-emerald-400"
                  value={birthday}
                  onChange={(event) => setBirthday(event.target.value)}
                />
              </label>

              <label className="block text-sm text-slate-600">
                性别（选填）
                <select
                  className="mt-1 w-full rounded-lg border border-slate-200 px-3 py-2 outline-none focus:border-emerald-400"
                  value={gender}
                  onChange={(event) => setGender(event.target.value)}
                >
                  <option value="">不填</option>
                  {GENDER_OPTIONS.map((option) => (
                    <option key={option.value} value={option.value}>
                      {option.label}
                    </option>
                  ))}
                </select>
              </label>
            </>
          )}

          <label className="block text-sm text-slate-600">
            密码
            <input
              type="password"
              className="mt-1 w-full rounded-lg border border-slate-200 px-3 py-2 outline-none focus:border-emerald-400"
              value={password}
              onChange={(event) => setPassword(event.target.value)}
              autoComplete={mode === 'login' ? 'current-password' : 'new-password'}
              required
            />
          </label>

          {mode === 'register' && (
            <label className="block text-sm text-slate-600">
              确认密码
              <input
                type="password"
                className="mt-1 w-full rounded-lg border border-slate-200 px-3 py-2 outline-none focus:border-emerald-400"
                value={confirmPassword}
                onChange={(event) => setConfirmPassword(event.target.value)}
                required
              />
            </label>
          )}

          {error && <p className="rounded-lg bg-rose-50 px-3 py-2 text-sm text-rose-600">{error}</p>}

          <button
            type="submit"
            disabled={loading}
            className="w-full rounded-lg bg-emerald-500 py-2 text-white transition hover:bg-emerald-600 disabled:opacity-60"
          >
            {loading ? '处理中…' : mode === 'login' ? '登录' : '注册并登录'}
          </button>
        </form>

        <button
          type="button"
          className="mt-4 w-full text-sm text-slate-500 hover:text-emerald-600"
          onClick={() => {
            setError(null)
            setMode(mode === 'login' ? 'register' : 'login')
          }}
        >
          {mode === 'login' ? '还没有账号？去注册' : '已有账号？去登录'}
        </button>
      </div>
    </div>
  )
}
