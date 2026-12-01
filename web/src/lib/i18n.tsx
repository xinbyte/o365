import { safeStorageGet, safeStorageSet } from './safe'
import { zh } from './i18n-zh'
import { createContext, useContext, useEffect, useMemo, useRef, useState, type ReactNode } from 'react'

export type Lang = 'zh' | 'en'

interface LanguageContextValue {
  lang: Lang
  setLang: (lang: Lang) => void
  toggle: () => void
  t: (key: string, vars?: Record<string, string | number>) => string
}

const LanguageContext = createContext<LanguageContextValue | null>(null)


const patterns: Array<[RegExp, string]> = [
  [/^(\d[\d,]*)\s+users?$/i, '$1 位用户'],
  [/^(\d[\d,]*)\s+users · page (\d+) of (\d+)$/i, '$1 位用户 · 第 $2 页，共 $3 页'],
  [/^(\d+)\s+selected$/i, '已选择 $1 项'],
  [/^(\d+)\s+open$/i, '$1 个待处理'],
  [/^(\d+)\s+active$/i, '$1 个活跃'],
  [/^(\d+)\s+tenants?$/i, '$1 个租户'],
  [/^(\d+)\s+domains?$/i, '$1 个域名'],
  [/^(\d+)\s+SKUs?$/i, '$1 个 SKU'],
  [/^(\d+)\s+codes?$/i, '$1 个邀请码'],
  [/^(\d+)\s+recent$/i, '最近 $1 条'],
  [/^(\d+)\s+seats?$/i, '$1 个席位'],
  [/^(\d+)\s+seats? remain/i, '剩余 $1 个席位'],
  [/^(\d+)\s+days?$/i, '$1 天'],
  [/^(\d+)d$/i, '$1 天'],
  [/^(\d+)d expired$/i, '已过期 $1 天'],
  [/^(\d+)\s+days? left$/i, '剩余 $1 天'],
  [/^\+(\d+) this month$/i, '本月 +$1'],
  [/^\+([\d.]+)% MoM$/i, '环比 +$1%'],
  [/^\+(\d+)pp MoM$/i, '环比 +$1pp'],
  [/^-(\d+) disabled$/i, '$1 个已禁用'],
  [/^(\d+) pending$/i, '$1 个待处理'],
  [/^(\d+) critical$/i, '$1 个严重'],
  [/^(\d+)% utilized$/i, '已使用 $1%'],
  [/^(\d+)\/(\d+) verified$/i, '已验证 $1/$2'],
  [/^Last run (.+)$/i, '上次运行 $1'],
  [/^Last sync (.+)$/i, '最近同步 $1'],
  [/^(\d+)\s+min$/i, '$1 分钟'],
  [/^(\d+)\s+min ago$/i, '$1 分钟前'],
  [/^(\d+)\s+h ago$/i, '$1 小时前'],
  [/^(\d+)\s+m ago$/i, '$1 分钟前'],
  [/^(\d+)\s+d ago$/i, '$1 天前'],
  [/^(\d+)\s+days? ago$/i, '$1 天前'],
  [/^Today (.+)$/i, '今天 $1'],
  [/^Yesterday (.+)$/i, '昨天 $1'],
  [/^Every (.+)$/i, '每 $1'],
  [/^Expires in (\d+) days$/i, '$1 天后到期'],
  [/^(\d+)\s+users? in this tenant\. Search, filter, and act on accounts without leaving the list\.$/i, '$1 位用户。无需离开列表即可搜索、筛选和操作账户。'],
  [/^(\d+)\s+global administrators? in this tenant\.$/i, '此租户有 $1 位全局管理员。'],
  [/^(\d+)\s+accounts? will be deleted\.$/i, '$1 个账户将被删除。'],
  [/^Delete (\d+) users?\?$/i, '删除 $1 位用户？'],
  [/^Create user in (.+)$/i, '在 $1 中创建用户'],
  [/^(\d+)\s+permissions? missing$/i, '缺少 $1 项权限'],
  [/^(\d+)\s+assignments?$/i, '$1 个分配'],
  [/^Assign license to (\d+) user[s]?$/i, '分配许可证给 $1 位用户'],
  [/^(\d+)\s+of\s+(\d+)\s+users created$/i, '已创建 $1 / $2 位用户'],
  [/^(\d+)\s+of\s+(\d+)\s+completed$/i, '已完成 $1 / $2'],
  [/^(\d+)\s+tenant needs attention$/i, '$1 个租户需要关注'],
  [/^(\d+)\s+tenants need attention$/i, '$1 个租户需要关注'],
  [/^Users \((\d[\d,]*)\)$/i, '用户 ($1)'],
  [/^Backend · (ADMIN|OPERATOR|VIEWER)$/i, '后端 · $1'],
  [/^(.+) · Tenant ID (.+)$/i, '$1 · 租户 ID $2'],
  [/^(\d+)% headroom$/i, '$1% 余量'],
  [/^App registrations and credential state returned by Microsoft Graph for (.+)\.$/i, 'Microsoft Graph 返回的 $1 应用注册和凭据状态。'],
  [/^Operation failed: (.+)$/i, '操作失败：$1'],
  [/^Unknown job type: (.+)$/i, '未知任务类型：$1'],
  [/^(\d+) of (\d+) SKUs$/i, '$1 / $2 个 SKU'],
  [/^(\d+) of (\d+) SKUs are included\.$/i, '已纳入 $1 / $2 个 SKU。'],
  [/^(\d+)\/(\d+) tenants$/i, '$1/$2 个租户'],
  [/^No results for “(.+)”$/i, '未找到与“$1”匹配的结果'],
  [/^(\d+) \/ page$/i, '$1 / 页'],
]

const exactEn = (key: string, vars?: Record<string, string | number>) => {
  if (!vars) return key
  return Object.entries(vars).reduce((value, [name, replacement]) => value.replaceAll(`{${name}}`, String(replacement)), key)
}

function translateCore(core: string, lang: Lang) {
  if (lang === 'en') return core
  const direct = zh[core]
  if (direct) return direct
  for (const [pattern, replacement] of patterns) {
    if (pattern.test(core)) return core.replace(pattern, replacement)
  }
  return core
}

function translateText(text: string, lang: Lang) {
  const leading = text.match(/^\s*/)?.[0] ?? ''
  const trailing = text.match(/\s*$/)?.[0] ?? ''
  const core = text.slice(leading.length, text.length - trailing.length)
  if (!core) return text
  const translated = translateCore(core, lang)
  return translated === core ? text : `${leading}${translated}${trailing}`
}

interface TextRecord {
  source: string
  translated: string
}

const textRecords = new WeakMap<Text, TextRecord>()
const attrRecords = new WeakMap<Element, Map<string, TextRecord>>()
const attrs = ['placeholder', 'title', 'aria-label', 'alt']

function translateTextNode(node: Text, lang: Lang) {
  const parent = node.parentElement
  if (!parent || parent.closest('[data-i18n-ignore], script, style, code, pre')) return
  const value = node.nodeValue ?? ''
  if (lang === 'zh') {
    const record = textRecords.get(node)
    if (record && value === record.translated) return
    const translated = translateText(value, 'zh')
    if (translated !== value) {
      textRecords.set(node, { source: value, translated })
      node.nodeValue = translated
    }
  } else {
    const record = textRecords.get(node)
    if (record) {
      if (value === record.translated) node.nodeValue = record.source
      textRecords.delete(node)
    }
  }
}

function applyLanguage(lang: Lang, roots?: Node[]) {
  const targets = roots && roots.length > 0 ? roots : [document.body]
  const elements = new Set<HTMLElement>()
  for (const root of targets) {
    if (!root.isConnected) continue
    if (root.nodeType === Node.TEXT_NODE) {
      translateTextNode(root as Text, lang)
      continue
    }
    if (root.nodeType !== Node.ELEMENT_NODE) continue
    const el = root as HTMLElement
    if (el.closest('[data-i18n-ignore], script, style, code, pre')) continue
    elements.add(el)
    const walker = document.createTreeWalker(el, NodeFilter.SHOW_TEXT, {
      acceptNode(node) {
        const parent = node.parentElement
        if (!parent) return NodeFilter.FILTER_REJECT
        if (parent.closest('[data-i18n-ignore], script, style, code, pre')) return NodeFilter.FILTER_REJECT
        return NodeFilter.FILTER_ACCEPT
      },
    })
    let current: Node | null = walker.nextNode()
    while (current) {
      translateTextNode(current as Text, lang)
      current = walker.nextNode()
    }
    el.querySelectorAll<HTMLElement>('*').forEach((child) => elements.add(child))
  }

  elements.forEach((element) => {
    if (element.closest('[data-i18n-ignore], script, style, code, pre')) return
    let recordMap = attrRecords.get(element)
    for (const attr of attrs) {
      const value = element.getAttribute(attr)
      if (!value) continue
      if (lang === 'zh') {
        const record = recordMap?.get(attr)
        if (record && value === record.translated) continue
        const translated = translateText(value, 'zh')
        if (translated !== value) {
          if (!recordMap) {
            recordMap = new Map()
            attrRecords.set(element, recordMap)
          }
          recordMap.set(attr, { source: value, translated })
          element.setAttribute(attr, translated)
        }
      } else {
        const record = recordMap?.get(attr)
        if (record) {
          if (value === record.translated) element.setAttribute(attr, record.source)
          recordMap?.delete(attr)
        }
      }
    }
  })
}

export function LanguageProvider({ children }: { children: ReactNode }) {
  const [lang, setLangState] = useState<Lang>(() => {
    const query = new URLSearchParams(window.location.search).get('lang')
    if (query === 'zh' || query === 'en') return query
    const stored = safeStorageGet('o365-lang')
    if (stored === 'zh' || stored === 'en') return stored
    return 'zh'
  })
  const langRef = useRef(lang)

  const setLang = (next: Lang) => {
    setLangState(next)
    safeStorageSet('o365-lang', next)
  }

  useEffect(() => {
    langRef.current = lang
    document.documentElement.lang = lang === 'zh' ? 'zh-CN' : 'en'
    let applying = false
    let rafId = 0
    const observeOpts = {
      childList: true,
      subtree: true,
      characterData: true,
      attributes: true,
      attributeFilter: attrs,
    }
    const pendingRoots = new Set<Node>()
    const run = (full = false) => {
      rafId = 0
      if (applying) return
      applying = true
      observer.disconnect()
      const roots = full ? undefined : Array.from(pendingRoots)
      pendingRoots.clear()
      applyLanguage(lang, roots)
      observer.observe(document.body, observeOpts)
      applying = false
    }
    const observer = new MutationObserver((records) => {
      if (applying) return
      for (const rec of records) {
        if (rec.type === 'childList') {
          rec.addedNodes.forEach((n) => pendingRoots.add(n))
        } else if (rec.target) {
          pendingRoots.add(rec.target)
        }
      }
      if (pendingRoots.size > 0 && rafId === 0) {
        rafId = window.requestAnimationFrame(() => run(false))
      }
    })
    observer.observe(document.body, observeOpts)
    run(true)
    const settleA = window.setTimeout(() => run(true), 120)
    const settleB = window.setTimeout(() => run(true), 700)
    return () => {
      observer.disconnect()
      if (rafId !== 0) window.cancelAnimationFrame(rafId)
      window.clearTimeout(settleA)
      window.clearTimeout(settleB)
    }
  }, [lang])

  const value = useMemo<LanguageContextValue>(() => ({
    lang,
    setLang,
    toggle: () => setLang(lang === 'zh' ? 'en' : 'zh'),
    t: (key: string, vars?: Record<string, string | number>) => {
      const translated = lang === 'zh' ? (zh[key] ?? translateCore(key, 'zh')) : exactEn(key, vars)
      if (!vars) return translated
      return Object.entries(vars).reduce((text, [name, replacement]) => text.replaceAll(`{${name}}`, String(replacement)), translated)
    },
  }), [lang])

  return <LanguageContext.Provider value={value}>{children}</LanguageContext.Provider>
}

export function useLanguage() {
  const ctx = useContext(LanguageContext)
  if (!ctx) throw new Error('useLanguage must be used inside LanguageProvider')
  return ctx
}
