import { onBeforeUnmount, ref } from 'vue'
import { TOKEN_KEY } from '../../api/http'

export function useProtectedImages() {
  const previews = ref({})
  const sources = new Map()
  let disposed = false

  function revoke(url) {
    if (url && url.startsWith('blob:')) {
      URL.revokeObjectURL(url)
    }
  }

  async function load(key, source) {
    if (!source || disposed || sources.get(key) === source) return
    sources.set(key, source)
    const token = localStorage.getItem(TOKEN_KEY)
    try {
      const res = await fetch(source, {
        headers: token ? { Authorization: `Bearer ${token}` } : {}
      })
      if (!res.ok) return
      const objectUrl = URL.createObjectURL(await res.blob())
      if (disposed || sources.get(key) !== source) {
        revoke(objectUrl)
        return
      }
      revoke(previews.value[key])
      previews.value[key] = objectUrl
    } catch {
      // 图片加载失败不影响答题与报告内容展示。
    }
  }

  onBeforeUnmount(() => {
    disposed = true
    for (const url of Object.values(previews.value)) {
      revoke(url)
    }
  })

  return { previews, load }
}
