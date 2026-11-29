export const PICKER_ROLE_CODE = 'qgq_ticket_picker'

export type StaffRole = { id: number; code: string; name: string }

export const getStaffRoleOptions = (roles: StaffRole[]) =>
  roles
    .filter((role) => role.code === 'super_admin' || role.code === PICKER_ROLE_CODE)
    .map((role) => ({ ...role, label: role.code === 'super_admin' ? '管理员' : '取票员' }))

// Existing custom roles require an explicit choice; never silently relabel broader access.
export const getSelectedStaffRole = (roleIds: number[], roles: StaffRole[]) => {
  const options = getStaffRoleOptions(roles)
  if (roleIds.length === 0) return options.find((role) => role.code === PICKER_ROLE_CODE)?.id
  if (roleIds.length === 1 && options.some((role) => role.id === roleIds[0])) return roleIds[0]
  return undefined
}
