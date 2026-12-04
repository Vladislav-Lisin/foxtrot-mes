<template>
  <div class="flex w-full flex-col gap-3 p-1">
    <h3 class="text-base font-semibold text-[var(--ink-1)]">
      Служба поддержки
    </h3>
    <p class="text-sm text-[var(--ink-2)]">
      По техническим вопросам, а также по вопросам сотрудничества, обращайтесь на почту.
    </p>
    <a
      href="mailto:foxtrot-support@gmail.com"
      class="flex items-center gap-2.5 rounded-lg border border-[var(--rule)] bg-[var(--paper-2)] px-3 py-2.5 text-sm text-[var(--ink-1)] transition hover:border-[var(--accent-line)]"
    >
      <UIcon name="i-lucide-mail" class="h-4 w-4 text-[var(--accent)]" />
      <span>
        <span class="block font-medium">foxtrot-support@gmail.com</span>
        <span class="block text-xs text-[var(--ink-2)]">Ответим в течение рабочего дня</span>
      </span>
    </a>
  </div>
</template>
