const timeFormatter = new Intl.DateTimeFormat('zh-CN', {
  month: '2-digit',
  day: '2-digit',
  hour: '2-digit',
  minute: '2-digit',
})

export const formatEpoch = (epochMillis: number): string => timeFormatter.format(new Date(epochMillis))

export const formatIso = (iso?: string): string => {
  if (!iso) return ''
  const date = new Date(iso)
  return Number.isNaN(date.getTime()) ? '' : timeFormatter.format(date)
}
