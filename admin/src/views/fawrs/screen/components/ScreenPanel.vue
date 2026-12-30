<template>
  <section class="screen-panel">
    <header class="panel-head">
      <div class="panel-heading">
        <span class="panel-mark"></span>
        <h2>{{ title }}</h2>
        <span v-if="hint" class="panel-hint">{{ hint }}</span>
      </div>
      <div class="panel-extra"><slot name="extra"></slot></div>
    </header>
    <div class="panel-body"><slot></slot></div>
  </section>
</template>

<script setup lang="ts">
defineProps<{ title: string; hint?: string }>();
</script>

<style scoped>
.screen-panel {
  min-height: 0;
  display: flex;
  flex-direction: column;
  background: linear-gradient(180deg, rgba(16, 27, 24, 0.96), rgba(11, 20, 18, 0.96));
  border: 1px solid rgba(151, 224, 203, 0.14);
  border-radius: 4px;
  box-shadow: inset 0 1px 0 rgba(237, 244, 239, 0.025);
  overflow: hidden;
}
.panel-head {
  height: 42px;
  flex: 0 0 42px;
  padding: 0 14px;
  display: flex;
  align-items: center;
  justify-content: space-between;
  border-bottom: 1px solid rgba(151, 224, 203, 0.08);
}
.panel-heading { display: flex; align-items: center; gap: 9px; min-width: 0; }
.panel-mark { width: 3px; height: 14px; background: #87e8d0; box-shadow: 0 0 10px rgba(135, 232, 208, 0.45); }
.panel-heading h2 { margin: 0; font-size: 16px; font-weight: 600; letter-spacing: 1px; color: #edf4ef; }
.panel-hint { color: #6f857b; font-size: 11px; white-space: nowrap; }
.panel-extra { display: flex; align-items: center; gap: 8px; color: #93a79e; font-size: 12px; }
.panel-body { flex: 1; min-height: 0; padding: 10px 12px 12px; box-sizing: border-box; }
</style>
