import { useEffect, useState, type ChangeEvent } from 'react'
import Avatar from '../../components/Avatar'
import { getCurrentUser, updatePassword, updateProfile, uploadAvatar } from '../../api/user'
import { GENDER_OPTIONS } from '../../lib/gender'

interface Props {
  open: boolean
  onClose: () => void
  onUpdated: () => void
}

type Tab = 'profile' | 'password'

export default function SettingsModal({ open, onClose, onUpdated }: Props) {
  const [tab, setTab] = useState<Tab>('profile')
  const [nickname, setNickname] = useState('')
  const [birthday, setBirthday] = useState('')
  const [gender, setGender] = useState('')
  const [avatar, setAvatar] = useState('')
  const [oldPassword, setOldPassword] = useState('')
  const [newPassword, setNewPassword] = useState('')
  const [confirmPassword, setConfirmPassword] = useState('')
  const [message, setMessage] = useState<{ type: 'ok' | 'err'; text: string } | null>(null)
  const [saving, setSaving] = useState(false)
  const [uploading, setUploading] = useState(false)

  // 每次打开都重新拉一次，避免显示过期资料
  useEffect(() => {
    if (!open) return
    setMessage(null)
    getCurrentUser()
      .then((user) => {
        setNickname(user.nickname ?? '')
        setBirthday(user.birthday ?? '')
        setGender(user.gender ? String(user.gender) : '')
        setAvatar(user.avatar ?? '')
      })
      .catch(() => setMessage({ type: 'err', text: '资料加载失败' }))
  }, [open])

  if (!open) return null

  const saveProfile = async (): Promise<void> => {
    setSaving(true)
    setMessage(null)
    try {
      await updateProfile({
        nickname: nickname.trim(),
        birthday: birthday || undefined,
        gender: gender ? Number(gender) : undefined,
        avatar: avatar.trim() || undefined,
      })
      setMessage({ type: 'ok', text: '资料已更新' })
      onUpdated()
    } catch (err) {
      setMessage({ type: 'err', text: err instanceof Error ? err.message : '保存失败' })
    } finally {
      setSaving(false)
    }
  }

  const handleAvatarFile = async (event: ChangeEvent<HTMLInputElement>): Promise<void> => {
    const file = event.target.files?.[0]
    event.target.value = ''
    if (!file) return
    if (file.size > 2 * 1024 * 1024) {
      setMessage({ type: 'err', text: '图片不能超过 2MB' })
      return
    }
    setUploading(true)
    setMessage(null)
    try {
      const url = await uploadAvatar(file)
      await updateProfile({ avatar: url })
      setAvatar(url)
      setMessage({ type: 'ok', text: '头像已更新' })
      onUpdated()
    } catch (err) {
      setMessage({ type: 'err', text: err instanceof Error ? err.message : '上传失败' })
    } finally {
      setUploading(false)
    }
  }

  const savePassword = async (): Promise<void> => {    if (newPassword !== confirmPassword) {
      setMessage({ type: 'err', text: '两次输入的新密码不一致' })
      return
    }
    setSaving(true)
    setMessage(null)
    try {
      await updatePassword({ oldPassword, newPassword, confirmPassword })
      setMessage({ type: 'ok', text: '密码已更新，下次登录用新密码' })
      setOldPassword('')
      setNewPassword('')
      setConfirmPassword('')
    } catch (err) {
      setMessage({ type: 'err', text: err instanceof Error ? err.message : '修改失败' })
    } finally {
      setSaving(false)
    }
  }

  return (
    <div className="fixed inset-0 z-30 flex items-center justify-center bg-slate-900/40 px-4">
      <div className="w-full max-w-md rounded-2xl bg-white p-6 shadow-xl">
        <div className="flex items-center justify-between">
          <h3 className="text-base font-medium text-slate-800">设置</h3>
          <button type="button" className="text-slate-400 hover:text-slate-600" onClick={onClose}>
            关闭
          </button>
        </div>

        <div className="mt-4 flex gap-1 border-b border-slate-100 text-sm">
          {([
            ['profile', '个人资料'],
            ['password', '修改密码'],
          ] as [Tab, string][]).map(([key, label]) => (
            <button
              key={key}
              type="button"
              onClick={() => {
                setTab(key)
                setMessage(null)
              }}
              className={`-mb-px border-b-2 px-3 py-2 ${
                tab === key
                  ? 'border-emerald-500 text-emerald-700'
                  : 'border-transparent text-slate-500 hover:text-slate-700'
              }`}
            >
              {label}
            </button>
          ))}
        </div>

        {tab === 'profile' && (
          <div className="mt-4 space-y-3">
            <div className="flex items-center gap-3">
              <Avatar name={nickname || '我'} src={avatar.trim() || undefined} className="h-12 w-12 text-base" />
              <div className="flex-1">
                <p className="text-xs text-slate-400">上传图片（≤2MB，jpg / png / webp），或直接填地址</p>
                <label className="mt-1 inline-block cursor-pointer rounded-lg border border-slate-200 px-3 py-1 text-xs text-slate-600 hover:border-emerald-400">
                  {uploading ? '上传中…' : '上传图片'}
                  <input
                    type="file"
                    accept="image/jpeg,image/png,image/webp"
                    className="hidden"
                    disabled={uploading}
                    onChange={(event) => void handleAvatarFile(event)}
                  />
                </label>
              </div>
            </div>
            <label className="block text-sm text-slate-600">
              头像地址
              <input
                value={avatar}
                maxLength={255}
                onChange={(event) => setAvatar(event.target.value)}
                placeholder="https://…（选填）"
                className="mt-1 w-full rounded-lg border border-slate-200 px-3 py-2 text-sm outline-none focus:border-emerald-400"
              />
            </label>
            <label className="block text-sm text-slate-600">
              昵称
              <input
                value={nickname}
                maxLength={50}
                onChange={(event) => setNickname(event.target.value)}
                placeholder="只用于显示，不会告诉 AI"
                className="mt-1 w-full rounded-lg border border-slate-200 px-3 py-2 text-sm outline-none focus:border-emerald-400"
              />
            </label>
            <label className="block text-sm text-slate-600">
              生日
              <input
                type="date"
                value={birthday}
                onChange={(event) => setBirthday(event.target.value)}
                className="mt-1 w-full rounded-lg border border-slate-200 px-3 py-2 text-sm outline-none focus:border-emerald-400"
              />
            </label>
            <label className="block text-sm text-slate-600">
              性别
              <select
                value={gender}
                onChange={(event) => setGender(event.target.value)}
                className="mt-1 w-full rounded-lg border border-slate-200 px-3 py-2 text-sm outline-none focus:border-emerald-400"
              >
                <option value="">不设置</option>
                {GENDER_OPTIONS.map((option) => (
                  <option key={option.value} value={option.value}>
                    {option.label}
                  </option>
                ))}
              </select>
            </label>
            <button
              type="button"
              disabled={saving}
              onClick={() => void saveProfile()}
              className="w-full rounded-lg bg-emerald-500 py-2 text-sm text-white hover:bg-emerald-600 disabled:opacity-60"
            >
              {saving ? '保存中…' : '保存资料'}
            </button>
          </div>
        )}

        {tab === 'password' && (
          <div className="mt-4 space-y-3">
            <label className="block text-sm text-slate-600">
              当前密码
              <input
                type="password"
                value={oldPassword}
                onChange={(event) => setOldPassword(event.target.value)}
                className="mt-1 w-full rounded-lg border border-slate-200 px-3 py-2 text-sm outline-none focus:border-emerald-400"
              />
            </label>
            <label className="block text-sm text-slate-600">
              新密码
              <input
                type="password"
                value={newPassword}
                onChange={(event) => setNewPassword(event.target.value)}
                className="mt-1 w-full rounded-lg border border-slate-200 px-3 py-2 text-sm outline-none focus:border-emerald-400"
              />
            </label>
            <label className="block text-sm text-slate-600">
              确认新密码
              <input
                type="password"
                value={confirmPassword}
                onChange={(event) => setConfirmPassword(event.target.value)}
                className="mt-1 w-full rounded-lg border border-slate-200 px-3 py-2 text-sm outline-none focus:border-emerald-400"
              />
            </label>
            <button
              type="button"
              disabled={saving}
              onClick={() => void savePassword()}
              className="w-full rounded-lg bg-emerald-500 py-2 text-sm text-white hover:bg-emerald-600 disabled:opacity-60"
            >
              {saving ? '提交中…' : '修改密码'}
            </button>
          </div>
        )}

        {message && (
          <p
            className={`mt-3 rounded-lg px-3 py-2 text-sm ${
              message.type === 'ok' ? 'bg-emerald-50 text-emerald-700' : 'bg-rose-50 text-rose-600'
            }`}
          >
            {message.text}
          </p>
        )}
      </div>
    </div>
  )
}
