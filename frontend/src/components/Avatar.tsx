import { useState } from 'react'

interface Props {
  name?: string
  src?: string
  // 头像尺寸用 tailwind 类控制，这里只决定形状与配色
  className?: string
}

// 有地址就显示图片，没有就用昵称首字兜底——避免空白框，也不用上传功能
export default function Avatar({ name, src, className = '' }: Props) {
  const base = `flex h-8 w-8 shrink-0 items-center justify-center overflow-hidden rounded-full text-xs ${className}`
  // 图片加载失败（文件被删 / 路径失效）时退回首字，否则浏览器会显示一个破图图标
  const [broken, setBroken] = useState(false)

  if (src && !broken) {
    return (
      <img
        src={src}
        alt={name ?? '头像'}
        className={`${base} object-cover`}
        onError={() => setBroken(true)}
      />
    )
  }

  const initial = (name ?? '?').trim().slice(0, 1).toUpperCase()
  return <div className={`${base} bg-emerald-100 font-medium text-emerald-700`}>{initial}</div>
}
