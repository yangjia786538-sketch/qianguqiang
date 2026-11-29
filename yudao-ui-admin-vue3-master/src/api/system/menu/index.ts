import request from '@/config/axios'
import { filterTicketMenuList, filterTicketMenus } from '@/config/ticketAdmin'
import { CACHE_KEY, useCache } from '@/hooks/web/useCache'

export interface MenuVO {
  id: number
  name: string
  permission: string
  type: number
  sort: number
  parentId: number
  path: string
  icon: string
  component: string
  componentName?: string
  status: number
  visible: boolean
  keepAlive: boolean
  alwaysShow?: boolean
  createTime: Date
}

// 查询菜单（精简）列表
export const getSimpleMenusList = async () => {
  const menus: Pick<MenuVO, 'id' | 'name' | 'parentId' | 'type'>[] = await request.get({
    url: '/system/menu/simple-list'
  })
  const { wsCache } = useCache()
  const retained = new Set<number>()
  const collect = (routes: AppCustomRouteRecordRaw[]) => {
    routes.forEach((route) => {
      if (route.id !== undefined) retained.add(Number(route.id))
      if (route.children) collect(route.children as AppCustomRouteRecordRaw[])
    })
  }
  collect(filterTicketMenus(wsCache.get(CACHE_KEY.ROLE_ROUTERS) || []))
  // Keep permission buttons only for the retained application screens.
  let added = true
  while (added) {
    added = false
    for (const menu of menus) {
      if (menu.type === 3 && retained.has(menu.parentId) && !retained.has(menu.id)) {
        retained.add(menu.id)
        added = true
      }
    }
  }
  return menus.filter((menu) => retained.has(menu.id))
}

// 查询菜单列表
export const getMenuList = async (params) => {
  // Filter the full tree first so name searches keep working without losing ancestors.
  const menus = filterTicketMenuList<MenuVO>(await request.get({ url: '/system/menu/list' }))
  return menus.filter(
    (menu) =>
      (!params?.name || menu.name.includes(params.name)) &&
      (params?.status === undefined || params.status === null || menu.status === params.status)
  )
}

// 获取菜单详情
export const getMenu = (id: number) => {
  return request.get({ url: '/system/menu/get?id=' + id })
}

// 新增菜单
export const createMenu = (data: MenuVO) => {
  return request.post({ url: '/system/menu/create', data })
}

// 修改菜单
export const updateMenu = (data: MenuVO) => {
  return request.put({ url: '/system/menu/update', data })
}

// 删除菜单
export const deleteMenu = (id: number) => {
  return request.delete({ url: '/system/menu/delete?id=' + id })
}
