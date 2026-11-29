import type { GoodsDimension, GoodsVariant } from '@/api/ticket'
export function buildCombinations(dimensions: GoodsDimension[]): string[][] {
  if (!dimensions.length || dimensions.some((d) => !d.values.length)) return []
  if (dimensions.reduce((n, d) => n * d.values.length, 1) > 200) return []
  return dimensions.reduce<string[][]>(
    (rows, d) => rows.flatMap((row) => d.values.map((value) => [...row, value])),
    [[]]
  )
}
export function reconcileVariants(
  dimensions: GoodsDimension[],
  previous: (GoodsVariant & { key: string; yuan: number })[]
) {
  const old = new Map(previous.map((row) => [JSON.stringify(row.values), row]))
  return buildCombinations(dimensions).map((values) => {
    const key = JSON.stringify(values)
    return (
      old.get(key) || {
        key,
        values,
        price: 100,
        yuan: 1,
        stock: 0,
        enabled: true,
        unit: '张',
        adultCount: 1,
        discountCount: 0,
        eligibility: ''
      }
    )
  })
}
