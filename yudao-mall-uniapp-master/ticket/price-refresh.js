import { onShow, onHide, onUnload, onPullDownRefresh } from '@dcloudio/uni-app';

// Share one cancellation scope across the reads for a single visible page.
export function usePageReads(reset) {
  let active;
  function stop() {
    if (active) {
      active.cancelled = true;
      for (const cancel of active.pending) cancel();
      active = null;
    }
    reset();
  }
  onHide(stop);
  onUnload(stop);
  return {
    start() {
      if (active) stop();
      active = { pending: new Set(), cancelled: false };
      return active;
    },
    finish(scope) {
      if (scope === active) stop();
    },
  };
}

// onLoad collects route parameters. onShow performs the first read as well as later returns.
export function usePriceRefresh(refresh, interval = 60000) {
  let timer;
  function stop() {
    clearInterval(timer);
    timer = undefined;
  }
  onShow(() => {
    stop();
    timer = setInterval(() => refresh(true), interval);
    return refresh(false);
  });
  onHide(stop);
  onUnload(stop);
  onPullDownRefresh(async () => {
    try {
      await refresh(false);
    } finally {
      uni.stopPullDownRefresh();
    }
  });
}
