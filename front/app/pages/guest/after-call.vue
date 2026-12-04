<script setup lang="ts">
// Страница после звонка для гостя: предлагаем регистрацию (без неё нельзя создавать конференции)
</script>

<template>
  <div class="flex min-h-[60vh] items-center justify-center p-4">
    <UPageCard class="w-full max-w-md border-[var(--rule)] bg-[var(--paper-3)]">
      <div class="flex flex-col items-center gap-4 text-center">
        <div class="flex h-14 w-14 items-center justify-center rounded-xl border border-[var(--accent-line)] bg-[var(--accent-soft)]">
          <UIcon name="i-lucide-phone-off" class="h-6 w-6 text-[var(--accent)]" />
        </div>
        <div class="text-lg font-semibold text-[var(--ink-1)]">
          Конференция завершена
        </div>
        <p class="text-sm text-[var(--ink-2)]">
          Хотите создавать свои конференции, ставить на них пароль и общаться в чатах? Зарегистрируйтесь.
        </p>
        <UButton color="primary" block label="Зарегистрироваться" @click="navigateTo('/authorization')" />
        <UButton variant="link" color="neutral" label="На главную" @click="navigateTo('/')" />
      </div>
    </UPageCard>
  </div>
</template>
