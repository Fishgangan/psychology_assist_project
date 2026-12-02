import { useCallback, useEffect, useState } from 'react'
import { fetchUserDetail, fetchUsers, resetUserPassword, updateUserStatus } from '../../api/admin'
import { genderLabel } from '../../lib/gender'
import type { UserDetail, UserInfo } from '../../types/api'

const PAGE_SIZE = 10

export default function UsersTab() {
  const [users, setUsers] = useState<UserInfo[]>([])
  const [total, setTotal] = useState(0)
  const [pageNum, setPageNum] = useState(1)
  const [keyword, setKeyword] = useState('')
  const [status, setStatus] = useState<number | undefined>(undefined)
  const [loading, setLoading] = useState(false)
  const [error, setError] = useState<string | null>(null)
  // 搜索词防抖：不然每敲一个字就打一次接口
  const [appliedKeyword, setAppliedKeyword] = useState('')

  useEffect(() => {
    const timer = window.setTimeout(() => setAppliedKeyword(keyword.trim()), 300)
    return () => window.clearTimeout(timer)
  }, [keyword])
  const [resetResult, setResetResult] = useState<{ username: string; password: string } | null>(null)
  const [detail, setDetail] = useState<UserDetail | null>(null)

  const load = useCallback(
    async (page: number): Promise<void> => {
      setLoading(true)
      setError(null)
      try {
        const data = await fetchUsers(page, PAGE_SIZE, appliedKeyword, status)
        setUsers(data.records)
        setTotal(data.total)
        setPageNum(page)
      } catch (err) {
        setError(err instanceof Error ? err.message : '加载失败')
      } finally {
        setLoading(false)
      }
    },
    [appliedKeyword, status],
  )

  useEffect(() => {
    void load(1)
  }, [load])

  const toggleStatus = async (user: UserInfo): Promise<void> => {
    try {
      const next = user.status === 1 ? 0 : 1
      await updateUserStatus(user.id, next)
      setUsers((prev) => prev.map((item) => (item.id === user.id ? { ...item, status: next } : item)))
    } catch (err) {
      setError(err instanceof Error ? err.message : '操作失败')
    }
  }

  const resetPassword = async (user: UserInfo): Promise<void> => {
    try {
      const data = await resetUserPassword(user.id)
      setResetResult({ username: user.username, password: data.password })
    } catch (err) {
      setError(err instanceof Error ? err.message : '操作失败')
    }
  }

  const openDetail = async (user: UserInfo): Promise<void> => {
    try {
      setDetail(await fetchUserDetail(user.id))
    } catch (err) {
      setError(err instanceof Error ? err.message : '加载失败')
    }
  }

  const totalPages = Math.max(1, Math.ceil(total / PAGE_SIZE))

  return (
    <div>
      <div className="mb-4 flex flex-wrap items-center gap-3">
        <input
          value={keyword}
          onChange={(event) => setKeyword(event.target.value)}
          placeholder="搜索用户名 / 昵称 / 邮箱"
          className="w-64 rounded-lg border border-slate-200 px-3 py-2 text-sm outline-none focus:border-emerald-400"
        />
        <select
          value={status ?? ''}
          onChange={(event) => setStatus(event.target.value === '' ? undefined : Number(event.target.value))}
          className="rounded-lg border border-slate-200 px-3 py-2 text-sm outline-none"
        >
          <option value="">全部状态</option>
          <option value="1">正常</option>
          <option value="0">禁用</option>
        </select>
        <button
          type="button"
          onClick={() => void load(1)}
          className="rounded-lg bg-emerald-500 px-4 py-2 text-sm text-white hover:bg-emerald-600"
        >
          查询
        </button>
        <span className="text-xs text-slate-400">共 {total} 人</span>
      </div>

      {error && <p className="mb-3 rounded-lg bg-rose-50 px-3 py-2 text-sm text-rose-600">{error}</p>}

      <div className="overflow-hidden rounded-xl border border-slate-200 bg-white">
        <table className="w-full text-sm">
          <thead className="bg-slate-50 text-left text-xs text-slate-500">
            <tr>
              <th className="px-4 py-3">ID</th>
              <th className="px-4 py-3">用户名</th>
              <th className="px-4 py-3">昵称</th>
              <th className="px-4 py-3">邮箱</th>
              <th className="px-4 py-3">状态</th>
              <th className="px-4 py-3">操作</th>
            </tr>
          </thead>
          <tbody>
            {users.map((user) => (
              <tr key={user.id} className="border-t border-slate-100">
                <td className="px-4 py-3 text-slate-400">{user.id}</td>
                <td className="px-4 py-3">{user.username}</td>
                <td className="px-4 py-3">{user.nickname || '-'}</td>
                <td className="px-4 py-3 text-slate-500">{user.email || '-'}</td>
                <td className="px-4 py-3">
                  <span
                    className={`rounded-full px-2 py-0.5 text-[11px] ${
                      user.status === 1 ? 'bg-emerald-50 text-emerald-700' : 'bg-rose-50 text-rose-600'
                    }`}
                  >
                    {user.status === 1 ? '正常' : '禁用'}
                  </span>
                </td>
                <td className="px-4 py-3">
                  <div className="flex gap-2 text-xs">
                    <button
                      type="button"
                      className="text-slate-500 hover:text-emerald-600"
                      onClick={() => void openDetail(user)}
                    >
                      详情
                    </button>
                    <button
                      type="button"
                      className="text-slate-500 hover:text-emerald-600"
                      onClick={() => void toggleStatus(user)}
                    >
                      {user.status === 1 ? '禁用' : '启用'}
                    </button>
                    <button
                      type="button"
                      className="text-slate-500 hover:text-amber-600"
                      onClick={() => void resetPassword(user)}
                    >
                      重置密码
                    </button>
                  </div>
                </td>
              </tr>
            ))}
            {users.length === 0 && !loading && (
              <tr>
                <td colSpan={6} className="px-4 py-10 text-center text-xs text-slate-400">
                  没有匹配的用户
                </td>
              </tr>
            )}
          </tbody>
        </table>
      </div>

      <div className="mt-3 flex items-center justify-end gap-3 text-sm text-slate-500">
        <button
          type="button"
          disabled={pageNum <= 1}
          onClick={() => void load(pageNum - 1)}
          className="rounded border border-slate-200 px-3 py-1 disabled:opacity-40"
        >
          上一页
        </button>
        <span>
          {pageNum} / {totalPages}
        </span>
        <button
          type="button"
          disabled={pageNum >= totalPages}
          onClick={() => void load(pageNum + 1)}
          className="rounded border border-slate-200 px-3 py-1 disabled:opacity-40"
        >
          下一页
        </button>
      </div>

      {resetResult && (
        <div className="fixed inset-0 z-20 flex items-center justify-center bg-slate-900/40 px-4">
          <div className="w-full max-w-sm rounded-2xl bg-white p-6 shadow-xl">
            <h3 className="text-base font-medium text-slate-800">密码已重置</h3>
            <p className="mt-2 text-sm text-slate-500">
              {resetResult.username} 的新密码（只显示这一次）：
            </p>
            <p className="mt-2 rounded-lg bg-slate-100 px-3 py-2 font-mono text-lg tracking-wider text-slate-800">
              {resetResult.password}
            </p>
            <button
              type="button"
              className="mt-2 w-full rounded-lg border border-slate-200 py-1.5 text-xs text-slate-600 hover:border-slate-300"
              onClick={() => {
                // clipboard 只在 HTTPS / localhost 可用，这里给个降级提示
                navigator.clipboard
                  .writeText(resetResult.password)
                  .then(() => setError('已复制到剪贴板'))
                  .catch(() => setError('浏览器不允许复制，请手动选中（注意别带空格）'))
              }}
            >
              复制密码
            </button>
            <button
              type="button"
              onClick={() => setResetResult(null)}
              className="mt-5 w-full rounded-lg bg-emerald-500 py-2 text-sm text-white hover:bg-emerald-600"
            >
              我已记下
            </button>
          </div>
        </div>
      )}

      {detail && (
        <div className="fixed inset-0 z-20 flex items-center justify-center bg-slate-900/40 px-4">
          <div className="w-full max-w-md rounded-2xl bg-white p-6 shadow-xl">
            <div className="flex items-center justify-between">
              <h3 className="text-base font-medium text-slate-800">用户详情</h3>
              <button type="button" className="text-slate-400 hover:text-slate-600" onClick={() => setDetail(null)}>
                关闭
              </button>
            </div>
            <dl className="mt-4 grid grid-cols-2 gap-x-4 gap-y-2 text-sm">
              {[
                ['ID', detail.id],
                ['用户名', detail.username],
                ['昵称', detail.nickname || '-'],
                ['邮箱', detail.email || '-'],
                ['手机', detail.phone || '-'],
                ['性别', genderLabel(detail.gender)],
                ['生日', detail.birthday || '-'],
                ['角色', detail.userType === 2 ? '管理员' : '普通用户'],
                ['状态', detail.status === 1 ? '正常' : '禁用'],
                ['注册时间', detail.createdAt || '-'],
                ['更新时间', detail.updatedAt || '-'],
              ].map(([label, value]) => (
                <div key={String(label)} className="contents">
                  <dt className="text-slate-400">{label}</dt>
                  <dd className="break-all text-slate-700">{String(value)}</dd>
                </div>
              ))}
            </dl>
          </div>
        </div>
      )}
    </div>
  )
}
