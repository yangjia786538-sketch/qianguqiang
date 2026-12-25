import { revealOrderVisitor, revealOrderVisitors, type TicketVisitor } from '@/api/ticket'

// Group cells rendered together, without caching plaintext between queries or pages.
const pending = new Map<string, {
  ids: Set<string>
  result: Promise<Record<string, TicketVisitor>>
}>()

export async function loadVisitor(id: string, purpose: string): Promise<TicketVisitor> {
  let group = pending.get(purpose)
  if (!group || group.ids.size >= 20) {
    const ids = new Set<string>()
    const result = Promise.resolve().then(async () => {
      if (pending.get(purpose)?.ids === ids) pending.delete(purpose)
      if (ids.size === 1) return { [id]: await revealOrderVisitor({ id, purpose }) }
      return revealOrderVisitors({ ids: [...ids], purpose })
    })
    group = { ids, result }
    pending.set(purpose, group)
  }
  group.ids.add(id)
  const guests = await group.result
  if (!Object.prototype.hasOwnProperty.call(guests, id)) throw new Error('游客信息读取失败')
  return guests[id]
}
