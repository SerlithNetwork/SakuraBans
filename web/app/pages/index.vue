<script setup lang="ts">
useSeoMeta({
  title: '',
  description: 'SakuraBans is a punishment plugin for Minecraft networks: bans, mutes, warnings and kicks with scopes, templates, alt detection and network sync.'
})

const { links } = useAppConfig()

const features = [
  {
    icon: 'i-lucide-gavel',
    title: 'Punishments with scopes',
    description: 'Ban, mute, warn and kick players, addresses or address ranges: everywhere, on one server, or on a category of servers.',
    to: '/docs/guides/scopes'
  },
  {
    icon: 'i-lucide-list-ordered',
    title: 'Templates and ladders',
    description: 'Presets fill in a punishment for you. Ladders escalate repeat offenses from a warning up to a ban.',
    to: '/docs/guides/templates'
  },
  {
    icon: 'i-lucide-users',
    title: 'Alt detection',
    description: 'Find accounts that share an address, and choose how far an address ban reaches.',
    to: '/docs/guides/alts'
  },
  {
    icon: 'i-lucide-network',
    title: 'Network sync',
    description: 'Servers that share a database share their punishments within seconds.',
    to: '/docs/guides/networks'
  },
  {
    icon: 'i-lucide-gauge',
    title: 'Staff limits',
    description: 'Set maximum durations and cooldowns per staff group, or require templates.',
    to: '/docs/configuration/limits'
  },
  {
    icon: 'i-lucide-webhook',
    title: 'Discord webhooks',
    description: 'Post each kind of punishment to its own channel with its own embed.',
    to: '/docs/configuration/webhooks'
  },
  {
    icon: 'i-lucide-import',
    title: 'Importers',
    description: 'Bring your punishments over from LiteBans, LibertyBans, AdvancedBan, BanManager or the Vanilla ban lists.',
    to: '/docs/guides/importing'
  },
  {
    icon: 'i-lucide-sliders-horizontal',
    title: 'Web editor',
    description: 'Edit settings, messages and templates in the browser. Nothing changes until you apply it on the server.',
    to: '/docs/web-editor'
  }
]
</script>

<template>
  <div>
    <UPageHero
      title="Punishments for Minecraft Networks"
      description="Bans, mutes, warnings and kicks, with scopes, templates, alt detection and network sync."
      :links="[
        { label: 'Get started', to: '/docs/getting-started/installation', trailingIcon: 'i-lucide-arrow-right', size: 'xl' },
        { label: 'Open the editor', to: '/editor', color: 'neutral', variant: 'subtle', icon: 'i-lucide-sliders-horizontal', size: 'xl' },
        ...(links.download ? [{ label: 'Download', to: links.download, target: '_blank', color: 'neutral' as const, variant: 'outline' as const, icon: 'i-lucide-download', size: 'xl' as const }] : [])
      ]"
    />

    <UPageSection title="Features">
      <UPageGrid>
        <UPageCard
          v-for="feature in features"
          :key="feature.title"
          :icon="feature.icon"
          :title="feature.title"
          :description="feature.description"
          :to="feature.to"
          variant="subtle"
        />
      </UPageGrid>
    </UPageSection>

    <UPageSection
      title="Where it runs"
      description="Install SakuraBans on the proxy or on the backends, never on both."
    >
      <div class="grid gap-4 md:grid-cols-2">
        <UPageCard
          icon="i-lucide-route"
          title="On the proxy"
          description="One instance enforces punishments for the whole network."
          to="/docs/getting-started/installation#on-the-proxy"
          variant="outline"
        />
        <UPageCard
          icon="i-lucide-server"
          title="On the backends"
          description="Every server enforces punishments itself and shares them through one database."
          to="/docs/getting-started/installation#on-the-backends"
          variant="outline"
        />
      </div>
    </UPageSection>

    <UPageSection>
      <UPageCTA
        title="Read the documentation"
        description="Installation, configuration, commands and permissions."
        variant="subtle"
        :links="[
          { label: 'Documentation', to: '/docs', trailingIcon: 'i-lucide-arrow-right' }
        ]"
      />
    </UPageSection>
  </div>
</template>
