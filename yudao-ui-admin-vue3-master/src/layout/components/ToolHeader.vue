<script lang="tsx">
import { defineComponent, computed } from 'vue'
import { Collapse } from '@/layout/components/Collapse'
import { UserInfo } from '@/layout/components/UserInfo'
import { Breadcrumb } from '@/layout/components/Breadcrumb'
import { useAppStore } from '@/store/modules/app'
import { useDesign } from '@/hooks/web/useDesign'
import { isHorizontalMenuLayout, isMixedNavLayout, isTwoColumnLayout } from '@/utils/layout'
const { getPrefixCls, variables } = useDesign()
const prefixCls = getPrefixCls('tool-header')
export default defineComponent({
  name: 'ToolHeader',
  setup() {
    const appStore = useAppStore()
    const layout = computed(() => appStore.getLayout)
    const showSidebarControl = computed(
      () => !isHorizontalMenuLayout(layout.value) || isMixedNavLayout(layout.value)
    )
    const showBreadcrumb = computed(() => !isHorizontalMenuLayout(layout.value))
    return () => (
      <div
        id={`${variables.namespace}-tool-header`}
        class={[
          prefixCls,
          'h-[var(--top-tool-height)] relative px-[var(--top-tool-p-x)] flex items-center justify-between dark:bg-[var(--top-tool-dark-bg-color)]'
        ]}
      >
        <div class="h-full flex items-center min-w-0">
          {showSidebarControl.value && appStore.getHamburger && !isTwoColumnLayout(layout.value) ? (
            <Collapse class="header-action" color="var(--top-header-text-color)" />
          ) : undefined}
          {showBreadcrumb.value && appStore.getBreadcrumb ? (
            <Breadcrumb class="lt-md:hidden" />
          ) : undefined}
        </div>
        <div class="h-full flex items-center shrink-0">
          <UserInfo />
        </div>
      </div>
    )
  }
})
</script>
<style lang="scss" scoped>
$prefix-cls: #{$namespace}-tool-header;
.#{$prefix-cls} {
  transition: left var(--transition-time-02);
}
</style>
