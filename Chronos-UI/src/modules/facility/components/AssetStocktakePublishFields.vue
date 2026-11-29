<template>
  <el-form-item label="盘点名称" required><el-input v-model="form.title" maxlength="200" /></el-form-item>
  <el-form-item label="范围部门">
    <AssetDirectoryPicker v-model="form.departmentId" :organization-id="organizationId" kind="DEPARTMENT" placeholder="全部部门" />
  </el-form-item>
  <el-form-item label="范围场地">
    <AssetDirectoryPicker v-model="form.venueId" :organization-id="organizationId" kind="VENUE" placeholder="全部场地" />
  </el-form-item>
  <el-form-item label="定时发布时间">
    <el-date-picker v-model="form.publishAt" type="datetime" placeholder="留空立即发布" />
  </el-form-item>
</template>
<script setup>
import AssetDirectoryPicker from './AssetDirectoryPicker.vue'
defineProps({ organizationId: String, form: { type: Object, required: true } })
</script>
