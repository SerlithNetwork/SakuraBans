<script setup lang="ts">
// A template's or a step's broadcast: what players are told of the punishment instead of the
// network's public line for that type. Left out, the network's line (or the template's, on a
// step); an empty text tells players nothing.
import { NETWORK_COUNT_TAGS, messageTagsKnown } from '#shared/editor/countTags'
import { MAX_MESSAGE } from '#shared/editor/limits'
import { FALLBACK_BROADCAST_PLACEHOLDERS, NETWORK_BROADCAST_KEYS } from '#shared/editor/templates'
import { messageOverride } from '#shared/editor/draft'
import { fileText } from '#shared/editor/layers'
import { messageStyles, STYLE_COMPONENTS } from '#shared/editor/styles'
import { GLOBAL } from '#shared/protocol/schema'
import type { TemplateType } from '#shared/protocol/schema'
import { sampleFor } from '~/utils/samples'

type Mode = 'inherit' | 'own' | 'none'

const props = defineProps<{
  type: TemplateType
  label: string
  /** What "inherit" means, when not the network's line (a step: the template's). */
  inherits?: string
  error?: string
}>()

const broadcast = defineModel<string | null>({ required: true })
const store = useEditor()
const id = useId()

const networkKey = computed(() => NETWORK_BROADCAST_KEYS[props.type])
const networkField = computed(() => store.payload.value.messages?.fields.find(field => field.key === networkKey.value))
const networkText = computed(() => (networkField.value ? fileText(store.payload.value, 'en_US', networkKey.value) : ''))
const placeholders = computed(() => networkField.value?.placeholders ?? [...FALLBACK_BROADCAST_PLACEHOLDERS])
const samples = computed(() => Object.fromEntries(messageTagsKnown(placeholders.value).map(name => [name, sampleFor(name)])))
const styles = computed(() => messageStyles(key => store.payload.value.messages?.fields.some(field => field.key === key)
  ? messageOverride(store.payload.value, GLOBAL, 'en_US', key) ?? fileText(store.payload.value, 'en_US', key)
  : undefined))

// An emptied text stays "own" while it is being edited; read from a definition it is "none".
const writing = ref(false)
const mode = computed<Mode>(() => (broadcast.value === null
  ? 'inherit'
  : broadcast.value.trim() === '' && !writing.value ? 'none' : 'own'))
const modeItems = computed<Array<{ label: string, value: Mode }>>(() => [
  { label: props.inherits ?? `The network's line (${networkKey.value})`, value: 'inherit' },
  { label: 'Its own text', value: 'own' },
  { label: 'Nothing', value: 'none' }
])

function setMode(next: Mode) {
  writing.value = next === 'own'
  if (next === 'inherit') {
    broadcast.value = null
  } else if (next === 'none') {
    broadcast.value = ''
  } else if (broadcast.value === null || broadcast.value.trim() === '') {
    // Starts from the line it replaces.
    broadcast.value = networkText.value
  }
}

const textarea = useTemplateRef<{ textareaRef?: HTMLTextAreaElement | null }>('textarea')

function insert(name: string) {
  const element = textarea.value?.textareaRef
  const tag = `<${name}>`
  const current = broadcast.value ?? ''
  if (!element) {
    broadcast.value = current + tag
    return
  }
  const start = element.selectionStart ?? current.length
  const end = element.selectionEnd ?? start
  broadcast.value = current.slice(0, start) + tag + current.slice(end)
  nextTick(() => {
    element.focus()
    element.setSelectionRange(start + tag.length, start + tag.length)
  })
}
</script>

<template>
  <div class="space-y-2">
    <label
      :for="id"
      class="block text-sm font-medium"
    >{{ label }} <span class="font-normal text-muted">(public line in chat)</span></label>
    <USelect
      :id="id"
      :model-value="mode"
      :items="modeItems"
      class="w-full sm:w-72"
      @update:model-value="setMode($event as Mode)"
    />
    <p class="text-xs text-muted">
      <template v-if="mode === 'inherit'">
        Players read {{ inherits ? inherits.charAt(0).toLowerCase() + inherits.slice(1) : `the network's ${networkKey} line` }}.
      </template>
      <template v-else-if="mode === 'none'">
        Players are told nothing. Staff still get their notice.
      </template>
      <template v-else>
        Players read this instead. The same text is used for every locale; an empty text tells players nothing.
      </template>
      Only public punishments are broadcast (notifications.public, and not silent).
    </p>
    <template v-if="mode === 'own'">
      <UTextarea
        ref="textarea"
        :model-value="broadcast ?? ''"
        :rows="1"
        autoresize
        :maxrows="6"
        :maxlength="MAX_MESSAGE"
        :aria-label="label"
        class="w-full font-mono"
        spellcheck="false"
        :color="error ? 'error' : 'neutral'"
        @update:model-value="broadcast = String($event)"
      />
      <div class="flex flex-wrap items-center gap-1">
        <span class="text-xs text-muted">Insert:</span>
        <UButton
          v-for="name in [...placeholders, ...NETWORK_COUNT_TAGS, ...STYLE_COMPONENTS]"
          :key="name"
          :label="`<${name}>`"
          size="xs"
          color="neutral"
          variant="soft"
          class="font-mono"
          @click="insert(name)"
        />
      </div>
      <EditorMiniMessagePreview
        v-if="(broadcast ?? '').trim() !== ''"
        :text="broadcast ?? ''"
        :placeholders="samples"
        :components="styles.components"
        :colors="styles.colors"
        mode="chat"
      />
    </template>
    <p
      v-if="error"
      class="text-xs text-error"
    >
      {{ error }}
    </p>
  </div>
</template>
