// 后端 gender 是 Integer 且没有取值校验，这里自定义一套；数字一旦用出去就别改语义
export const GENDER_OPTIONS: { value: string; label: string }[] = [
  { value: '1', label: '男' },
  { value: '2', label: '女' },
  { value: '3', label: '武装直升机' },
  { value: '4', label: '沃尔玛购物袋' },
  { value: '5', label: '粉色电冰箱' },
  { value: '6', label: '黑白大彩电' },
]

export const genderLabel = (value?: number | null): string => {
  if (value == null) return '未设置'
  return GENDER_OPTIONS.find((option) => Number(option.value) === value)?.label ?? `其他（${value}）`
}
