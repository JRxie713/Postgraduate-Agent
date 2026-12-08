<script setup>
import { computed } from 'vue'

const props = defineProps({ content: { type: String, default: '' } })
const blocks = computed(() => parseBlocks(props.content))

function inlineTokens(text) {
  const tokens = []
  const pattern = /(\*\*([^*]+)\*\*|`([^`]+)`|\$([^$\n]+)\$)/g
  let cursor = 0
  let match
  while ((match = pattern.exec(text)) !== null) {
    if (match.index > cursor) tokens.push({ type: 'text', value: text.slice(cursor, match.index) })
    if (match[2]) tokens.push({ type: 'strong', value: match[2] })
    else if (match[3]) tokens.push({ type: 'code', value: match[3] })
    else tokens.push({ type: 'math', value: match[4] })
    cursor = pattern.lastIndex
  }
  if (cursor < text.length) tokens.push({ type: 'text', value: text.slice(cursor) })
  return tokens.length ? tokens : [{ type: 'text', value: text }]
}

function parseBlocks(content) {
  const lines = String(content || '')
    .replace(/\r\n/g, '\n')
    .split('\n')
  const result = []
  let index = 0
  const special = (line, next) =>
    /^```/.test(line.trim()) ||
    line.trim() === '$$' ||
    /^#{1,6}\s/.test(line) ||
    /^\s*([-*]|\d+\.)\s+/.test(line) ||
    /^>\s?/.test(line) ||
    (line.includes('|') && tableSeparator(next))
  while (index < lines.length) {
    const line = lines[index]
    if (!line.trim()) {
      index += 1
      continue
    }
    if (line.trim().startsWith('```')) {
      const language = line.trim().slice(3).trim()
      const values = []
      index += 1
      while (index < lines.length && !lines[index].trim().startsWith('```'))
        values.push(lines[index++])
      if (index < lines.length) index += 1
      result.push({ type: 'code', language, value: values.join('\n') })
      continue
    }
    if (line.trim() === '$$') {
      const values = []
      index += 1
      while (index < lines.length && lines[index].trim() !== '$$') values.push(lines[index++])
      if (index < lines.length) index += 1
      result.push({ type: 'math', value: values.join('\n') })
      continue
    }
    const heading = line.match(/^(#{1,6})\s+(.+)$/)
    if (heading) {
      result.push({ type: 'heading', level: heading[1].length, value: heading[2] })
      index += 1
      continue
    }
    if (line.includes('|') && tableSeparator(lines[index + 1])) {
      const headers = tableCells(line)
      index += 2
      const rows = []
      while (index < lines.length && lines[index].includes('|') && lines[index].trim())
        rows.push(tableCells(lines[index++]))
      result.push({ type: 'table', headers, rows })
      continue
    }
    if (/^\s*([-*]|\d+\.)\s+/.test(line)) {
      const ordered = /^\s*\d+\./.test(line)
      const items = []
      const matcher = ordered ? /^\s*\d+\.\s+(.+)$/ : /^\s*[-*]\s+(.+)$/
      while (index < lines.length) {
        const item = lines[index].match(matcher)
        if (!item) break
        items.push(item[1])
        index += 1
      }
      result.push({ type: ordered ? 'ordered' : 'unordered', items })
      continue
    }
    if (/^>\s?/.test(line)) {
      const values = []
      while (index < lines.length && /^>\s?/.test(lines[index]))
        values.push(lines[index++].replace(/^>\s?/, ''))
      result.push({ type: 'quote', value: values.join('\n') })
      continue
    }
    const values = [line]
    index += 1
    while (index < lines.length && lines[index].trim() && !special(lines[index], lines[index + 1]))
      values.push(lines[index++])
    result.push({ type: 'paragraph', value: values.join('\n') })
  }
  return result
}

function tableSeparator(line = '') {
  return /^\s*\|?\s*:?-{3,}:?\s*(\|\s*:?-{3,}:?\s*)+\|?\s*$/.test(line)
}
function tableCells(line) {
  return line
    .trim()
    .replace(/^\||\|$/g, '')
    .split('|')
    .map((cell) => cell.trim())
}
function copyCode(value) {
  navigator.clipboard?.writeText(value)
}
</script>

<template>
  <div class="rich-content">
    <template v-for="(block, blockIndex) in blocks" :key="blockIndex">
      <component
        :is="`h${Math.min(block.level + 2, 6)}`"
        v-if="block.type === 'heading'"
        class="heading"
        >{{ block.value }}</component
      >
      <p
        v-else-if="block.type === 'paragraph' || block.type === 'quote'"
        :class="{ quote: block.type === 'quote' }"
      >
        <template v-for="(token, tokenIndex) in inlineTokens(block.value)" :key="tokenIndex">
          <strong v-if="token.type === 'strong'">{{ token.value }}</strong>
          <code v-else-if="token.type === 'code'">{{ token.value }}</code>
          <span v-else-if="token.type === 'math'" class="inline-math">{{ token.value }}</span>
          <span v-else>{{ token.value }}</span>
        </template>
      </p>
      <component
        :is="block.type === 'ordered' ? 'ol' : 'ul'"
        v-else-if="block.type === 'ordered' || block.type === 'unordered'"
      >
        <li v-for="(item, itemIndex) in block.items" :key="itemIndex">
          <template v-for="(token, tokenIndex) in inlineTokens(item)" :key="tokenIndex">
            <strong v-if="token.type === 'strong'">{{ token.value }}</strong><code
              v-else-if="token.type === 'code'"
              >{{ token.value }}</code
            ><span v-else-if="token.type === 'math'" class="inline-math">{{ token.value }}</span
            ><span v-else>{{ token.value }}</span>
          </template>
        </li>
      </component>
      <div v-else-if="block.type === 'code'" class="code-block">
        <div>
          <span>{{ block.language || '代码' }}</span><button
            type="button"
            @click="copyCode(block.value)"
          >
            复制代码
          </button>
        </div>
        <pre><code>{{ block.value }}</code></pre>
      </div>
      <div v-else-if="block.type === 'math'" class="math-block">{{ block.value }}</div>
      <div v-else-if="block.type === 'table'" class="table-wrap">
        <table>
          <thead>
            <tr>
              <th v-for="(cell, i) in block.headers" :key="i">{{ cell }}</th>
            </tr>
          </thead>
          <tbody>
            <tr v-for="(row, r) in block.rows" :key="r">
              <td v-for="(cell, c) in row" :key="c">{{ cell }}</td>
            </tr>
          </tbody>
        </table>
      </div>
    </template>
  </div>
</template>

<style scoped>
.rich-content {
  white-space: normal;
}
.rich-content p {
  margin: 0 0 10px;
  white-space: pre-wrap;
}
.rich-content p:last-child {
  margin-bottom: 0;
}
.heading {
  margin: 12px 0 7px;
  font-size: 1em;
  color: #273b60;
}
.rich-content ul,
.rich-content ol {
  margin: 6px 0 12px;
  padding-left: 22px;
}
.rich-content li {
  margin: 4px 0;
}
.quote {
  padding-left: 10px;
  border-left: 3px solid #a9bff2;
  color: #586a88;
}
.rich-content code {
  padding: 1px 5px;
  border-radius: 4px;
  background: #edf1f8;
  font-family: Consolas, monospace;
}
.inline-math,
.math-block {
  font-family: 'Cambria Math', 'Times New Roman', serif;
  font-style: italic;
}
.math-block {
  margin: 10px 0;
  padding: 10px;
  overflow-x: auto;
  border-radius: 8px;
  background: #f3f6fb;
  text-align: center;
  white-space: pre-wrap;
}
.code-block {
  margin: 10px 0;
  border-radius: 9px;
  overflow: hidden;
  background: #172033;
  color: #e8edf6;
}
.code-block > div {
  display: flex;
  justify-content: space-between;
  padding: 6px 10px;
  background: #222e45;
  font-size: 11px;
}
.code-block button {
  border: 0;
  background: transparent;
  color: #b9cdf8;
  cursor: pointer;
}
.code-block pre {
  margin: 0;
  padding: 12px;
  overflow: auto;
}
.code-block pre code {
  padding: 0;
  background: transparent;
  color: inherit;
}
.table-wrap {
  margin: 10px 0;
  overflow-x: auto;
}
.table-wrap table {
  width: 100%;
  border-collapse: collapse;
  font-size: 12px;
}
.table-wrap th,
.table-wrap td {
  padding: 7px 9px;
  border: 1px solid #dfe6f2;
  text-align: left;
}
.table-wrap th {
  background: #edf3ff;
  color: #315cae;
}
</style>
