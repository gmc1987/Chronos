<template>
  <RouterView :route="location" />
</template>

<script setup>
import { provide } from 'vue'
import { routeLocationKey } from 'vue-router'

const props = defineProps({ location: { type: Object, required: true } })

// A cached page keeps its own params and query while other tabs navigate.
const route = {}
for (const key of Object.keys(props.location)) {
  Object.defineProperty(route, key, { enumerable: true, get: () => props.location[key] })
}
provide(routeLocationKey, route)
</script>
