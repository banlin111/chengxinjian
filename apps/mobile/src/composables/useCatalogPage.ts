import { ref, shallowRef } from 'vue';
import type { Page } from '../../../../contracts/models';

export function useCatalogPage<T>(fetchPage: (page: number) => Promise<Page<T>>) {
  const items = shallowRef<T[]>([]);
  const page = ref(0);
  const total = ref(0);
  const loading = ref(false);
  const errorMessage = ref('');
  let generation = 0;
  async function load(reset: boolean) {
    if (!reset && loading.value) return;
    const request = ++generation;
    if (reset) {
      page.value = 0;
      total.value = 0;
      items.value = [];
    }
    const next = page.value + 1;
    loading.value = true;
    errorMessage.value = '';
    try {
      const data = await fetchPage(next);
      if (generation !== request) return;
      items.value = reset ? data.items : items.value.concat(data.items);
      total.value = data.total;
      page.value = next;
    } catch (error) {
      if (generation === request) errorMessage.value = error instanceof Error ? error.message : '加载失败';
    } finally {
      if (generation === request) loading.value = false;
    }
  }
  return { items, page, total, loading, errorMessage, load };
}
