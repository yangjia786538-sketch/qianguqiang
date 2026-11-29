// Keep only the enabled ticket operations screens.
// This narrows navigation; API authorization remains enforced by the backend.
const ticketViews = new Set([
  'ticket/index',
  'system/user/index',
  'infra/file/index',
  'pay/app/index',
  'pay/order/index'
])

const normalizeView = (component?: string) =>
  (component || '').split(/[?#]/)[0].replace(/^\/+|\.(vue|tsx)$/g, '')

export const isTicketView = (component?: string): boolean =>
  ticketViews.has(normalizeView(component))

type MenuNode = {
  name?: string
  component?: string
  path?: string
  children?: MenuNode[]
}

// Traverse only menus supplied by the current user's permissions. Do not invent routes.
const menuLabels: Record<string, string> = {
  'system/user/index': '员工账号',
  'infra/file/index': '图片文件',
  'pay/app/index': '微信支付设置',
  'pay/order/index': '支付记录'
}

const pruneTicketMenus = <T extends MenuNode>(menus: T[]): T[] =>
  menus.flatMap((menu) => {
    if (/^(?:https?:)?\/\//i.test(menu.path || '')) return []
    const children = pruneTicketMenus(menu.children || [])
    if (!isTicketView(menu.component) && children.length === 0) return []
    const name =
      menuLabels[normalizeView(menu.component)] ||
      (menu.path === '/system' ? '系统设置' : menu.name)
    return [{ ...menu, name, ...(menu.children ? { children } : {}) } as T]
  })

export const filterTicketMenus = <T extends MenuNode>(menus: T[]): T[] =>
  pruneTicketMenus(menus).map((menu) => {
    // The original template nests files under two empty folders. Keep one direct entry.
    if (menu.path !== '/infra') return menu
    let leaf: MenuNode = menu
    let path = menu.path
    while (!isTicketView(leaf.component) && leaf.children?.length === 1) {
      leaf = leaf.children[0]
      path += '/' + (leaf.path || '').replace(/^\/+/, '')
    }
    if (!isTicketView(leaf.component)) return menu
    return { ...menu, ...leaf, path, parentId: 0, children: undefined } as T
  })

// The menu editor uses a flat list, including permission buttons beneath each screen.
export const filterTicketMenuList = <
  T extends { id: number; parentId: number; component?: string }
>(
  menus: T[]
): T[] => {
  const byId = new Map(menus.map((menu) => [menu.id, menu]))
  const screenIds = new Set(
    menus.filter((menu) => isTicketView(menu.component)).map((menu) => menu.id)
  )
  const retainedIds = new Set(screenIds)
  for (const id of screenIds) {
    let parentId = byId.get(id)?.parentId
    const seen = new Set<number>()
    while (parentId && !seen.has(parentId)) {
      seen.add(parentId)
      retainedIds.add(parentId)
      parentId = byId.get(parentId)?.parentId
    }
  }
  // Retain buttons and supporting menu entries of enabled screens, not siblings of folders.
  for (const menu of menus) {
    let parentId = menu.parentId
    const seen = new Set<number>()
    while (parentId && !seen.has(parentId)) {
      if (screenIds.has(parentId)) {
        retainedIds.add(menu.id)
        break
      }
      seen.add(parentId)
      parentId = byId.get(parentId)?.parentId || 0
    }
  }
  return menus.filter((menu) => retainedIds.has(menu.id))
}
