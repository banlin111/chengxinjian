<script setup lang="ts">
import { ref } from 'vue';
import { onShow, onHide } from '@dcloudio/uni-app';
import TimerPractice from '../../components/TimerPractice.vue';
const visible = ref(true);
onShow(() => { visible.value = true; });
onHide(() => { visible.value = false; });
</script>
<template><TimerPractice class="live-timer" :visible="visible" /></template>
