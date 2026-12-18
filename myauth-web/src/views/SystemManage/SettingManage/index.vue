<template>
  <a-card :bordered="false">
    <a-form-model
      ref="form"
      :model="entity"
      :rules="rules"
    >
      <a-form-model-item
        label="网站标题"
        prop="seoTitle"
      >
        <a-input
          v-model="entity.seoTitle"
          autocomplete="off"
          :disabled="settingFlag"
        />
      </a-form-model-item>
      <a-form-model-item
        label="网站关键词"
        prop="seoKeywords"
      >
        <a-input
          v-model="entity.seoKeywords"
          autocomplete="off"
          :disabled="settingFlag"
        />
      </a-form-model-item>
      <a-form-model-item
        label="网站描述"
        prop="seoDescription"
      >
        <a-textarea
          v-model="entity.seoDescription"
          autocomplete="off"
          :disabled="settingFlag"
          :rows="4"
        />
      </a-form-model-item>
      <a-form-model-item
        label="开放接口key"
        prop="openApiKey"
      >
        <a-input
          v-model="entity.openApiKey"
          autocomplete="off"
          :disabled="settingFlag"
        />
      </a-form-model-item>
      <a-form-model-item
        label="自助注册"
        prop="selfRegisterStatus"
      >
        <a-select
          v-model="entity.selfRegisterStatus"
          autocomplete="off"
          :disabled="settingFlag"
        >
          <a-select-option :key="1">开启</a-select-option>
          <a-select-option :key="0">关闭</a-select-option>
        </a-select>
      </a-form-model-item>
      <a-form-model-item
        label="自助修改账号"
        prop="selfChangeUserStatus"
      >
        <a-select
          v-model="entity.selfChangeUserStatus"
          autocomplete="off"
          :disabled="settingFlag"
        >
          <a-select-option :key="1">开启</a-select-option>
          <a-select-option :key="0">关闭</a-select-option>
        </a-select>
      </a-form-model-item>
      <a-form-model-item
        label="自助使用卡密"
        prop="selfUseCkeyStatus"
      >
        <a-select
          v-model="entity.selfUseCkeyStatus"
          autocomplete="off"
          :disabled="settingFlag"
        >
          <a-select-option :key="1">开启</a-select-option>
          <a-select-option :key="0">关闭</a-select-option>
        </a-select>
      </a-form-model-item>
      <a-form-model-item
        label="自助解绑"
        prop="selfUnbindStatus"
      >
        <a-select
          v-model="entity.selfUnbindStatus"
          autocomplete="off"
          :disabled="settingFlag"
        >
          <a-select-option :key="1">开启</a-select-option>
          <a-select-option :key="0">关闭</a-select-option>
        </a-select>
      </a-form-model-item>

      <a-divider orientation="left">安装包下载设置</a-divider>
      <a-form-model-item
        label="存储目录"
        prop="dlDir"
        extra="服务器本地目录，建议 jar 外部目录（如 C:/wwwroot/myauth/files）；修改后历史安装包不会自动迁移，需手动移动"
      >
        <a-input
          v-model="entity.dlDir"
          autocomplete="off"
          :disabled="settingFlag"
          placeholder="./files（默认，相对 Java 进程工作目录）"
        />
      </a-form-model-item>
      <a-form-model-item
        label="下载接口前缀"
        prop="dlUrlPrefix"
        extra="下载走后端接口，建议填完整域名（如 https://你的域名/myauth/dl/file/），SDK 获取下载链接时可直接使用"
      >
        <a-input
          v-model="entity.dlUrlPrefix"
          autocomplete="off"
          :disabled="settingFlag"
          placeholder="/myauth/dl/file/（默认）"
        />
      </a-form-model-item>
      <a-form-model-item
        label="下载页地址前缀"
        prop="dlPageBase"
        extra="公开下载页 /#/Soft/download 的站点根地址，建议填完整域名（如 https://你的域名/）"
      >
        <a-input
          v-model="entity.dlPageBase"
          autocomplete="off"
          :disabled="settingFlag"
          placeholder="/（默认）"
        />
      </a-form-model-item>
      <a-form-model-item
        label="票据有效期"
        prop="dlTicketTtl"
        extra="需登录下载的票据有效时间（秒），默认 3600（1 小时）"
      >
        <a-input-number
          v-model="entity.dlTicketTtl"
          :min="60"
          :disabled="settingFlag"
          style="width: 100%"
        />
      </a-form-model-item>

      <a-divider orientation="left">配置云（文件同步与共享）设置</a-divider>
      <a-form-model-item
        label="模块开关"
        prop="cloudEnabled"
      >
        <a-select
          v-model="entity.cloudEnabled"
          :disabled="settingFlag"
        >
          <a-select-option :key="1">开启</a-select-option>
          <a-select-option :key="0">关闭</a-select-option>
        </a-select>
      </a-form-model-item>
      <a-form-model-item
        label="上传审核"
        prop="cloudUploadAudit"
        extra="开启后新上传文件为待审核状态，管理员通过后其他人才能下载"
      >
        <a-select
          v-model="entity.cloudUploadAudit"
          :disabled="settingFlag"
        >
          <a-select-option :key="0">免审核</a-select-option>
          <a-select-option :key="1">需管理员审核</a-select-option>
        </a-select>
      </a-form-model-item>
      <a-form-model-item
        label="下载审核"
        prop="cloudDownloadAudit"
        extra="开启后每次下载申请需管理员审核，通过后签发短期下载票据"
      >
        <a-select
          v-model="entity.cloudDownloadAudit"
          :disabled="settingFlag"
        >
          <a-select-option :key="0">免审核</a-select-option>
          <a-select-option :key="1">需管理员审核</a-select-option>
        </a-select>
      </a-form-model-item>
      <a-form-model-item
        label="存储目录"
        prop="cloudDir"
        extra="与安装包目录隔离；修改后历史文件需手动迁移"
      >
        <a-input
          v-model="entity.cloudDir"
          :disabled="settingFlag"
          placeholder="./cloudfiles（默认）"
        />
      </a-form-model-item>
      <a-form-model-item
        label="分享链接前缀"
        prop="cloudUrlPrefix"
        extra="建议填完整域名，如 https://你的域名/myauth/cloud/s/"
      >
        <a-input
          v-model="entity.cloudUrlPrefix"
          :disabled="settingFlag"
          placeholder="/myauth/cloud/s/（默认）"
        />
      </a-form-model-item>
      <a-form-model-item
        label="单文件上限(MB)"
        prop="cloudMaxFileSizeMb"
      >
        <a-input-number
          v-model="entity.cloudMaxFileSizeMb"
          :min="1"
          :disabled="settingFlag"
          style="width: 100%"
        />
      </a-form-model-item>
      <a-form-model-item
        label="用户配额(MB)"
        prop="cloudUserQuotaMb"
      >
        <a-input-number
          v-model="entity.cloudUserQuotaMb"
          :min="1"
          :disabled="settingFlag"
          style="width: 100%"
        />
      </a-form-model-item>
      <a-form-model-item
        label="每日流量(MB)"
        prop="cloudDailyTrafficMb"
        extra="单用户每自然日下载流量上限"
      >
        <a-input-number
          v-model="entity.cloudDailyTrafficMb"
          :min="1"
          :disabled="settingFlag"
          style="width: 100%"
        />
      </a-form-model-item>
      <a-form-model-item
        label="每小时请求上限"
        prop="cloudRateLimitHour"
        extra="按用户与IP分别计数，任一超限即拒绝"
      >
        <a-input-number
          v-model="entity.cloudRateLimitHour"
          :min="1"
          :disabled="settingFlag"
          style="width: 100%"
        />
      </a-form-model-item>
      <a-form-model-item
        label="会话有效期(秒)"
        prop="cloudSessionTtl"
      >
        <a-input-number
          v-model="entity.cloudSessionTtl"
          :min="60"
          :disabled="settingFlag"
          style="width: 100%"
        />
      </a-form-model-item>
      <a-form-model-item
        label="下载票据有效期(秒)"
        prop="cloudTicketTtl"
      >
        <a-input-number
          v-model="entity.cloudTicketTtl"
          :min="60"
          :disabled="settingFlag"
          style="width: 100%"
        />
      </a-form-model-item>
      <a-divider orientation="left">配置桶（管理员建桶并分配）设置</a-divider>
      <a-form-model-item
        label="功能总开关"
        prop="bucketEnabled"
      >
        <a-select v-model="entity.bucketEnabled" :disabled="settingFlag" style="width: 100%">
          <a-select-option :value="1">开启</a-select-option>
          <a-select-option :value="0">关闭</a-select-option>
        </a-select>
      </a-form-model-item>
      <a-form-model-item
        label="会话有效期(秒)"
        prop="bucketSessionTtl"
      >
        <a-input-number
          v-model="entity.bucketSessionTtl"
          :min="60"
          :disabled="settingFlag"
          style="width: 100%"
        />
      </a-form-model-item>
      <a-form-model-item
        label="每小时请求上限"
        prop="bucketRateLimitHour"
      >
        <a-input-number
          v-model="entity.bucketRateLimitHour"
          :min="10"
          :disabled="settingFlag"
          style="width: 100%"
        />
      </a-form-model-item>
    </a-form-model>
    <a-button
      @click="settingFlagChange"
      type="primary"
    >{{ flagText }}</a-button>
    <a-button
      style="margin-left:5px;"
      @click="submit"
      type="primary"
      :disabled="settingFlag"
    >提交</a-button>
  </a-card>
</template>

<script>

export default {
  mounted () {
   this.init()
  },
  data () {
    return {
      entity: {},
      rules: {
        seoTitle: [{ required: true, message: '必填' }],
        seoKeywords: [{ required: true, message: '必填' }],
        seoDescription: [{ required: true, message: '必填' }],
        openApiKey: [{ required: true, message: '必填' }]
      },
      layout: {
        labelCol: { span: 3 },
        wrapperCol: { span: 20 }
      },
      settingFlag: true,
      flagText: '修改设置信息'
    }
  },
  methods: {
    init () {
      this.$http.get('/myauth/web/getConfig').then(resJson => {
        if (resJson.success) {
          const entity = resJson.result || {}
          // 老数据/未配置时给表单展示默认值，留空则后端按默认值运行
          if (entity.dlDir == null) entity.dlDir = './files'
          if (entity.dlUrlPrefix == null) entity.dlUrlPrefix = '/myauth/dl/file/'
          if (entity.dlPageBase == null) entity.dlPageBase = '/'
          if (entity.dlTicketTtl == null) entity.dlTicketTtl = 3600
          if (entity.cloudEnabled == null) entity.cloudEnabled = 1
          if (entity.cloudUploadAudit == null) entity.cloudUploadAudit = 0
          if (entity.cloudDownloadAudit == null) entity.cloudDownloadAudit = 0
          if (entity.cloudDir == null) entity.cloudDir = './cloudfiles'
          if (entity.cloudUrlPrefix == null) entity.cloudUrlPrefix = '/myauth/cloud/s/'
          if (entity.cloudMaxFileSizeMb == null) entity.cloudMaxFileSizeMb = 10
          if (entity.cloudUserQuotaMb == null) entity.cloudUserQuotaMb = 100
          if (entity.cloudDailyTrafficMb == null) entity.cloudDailyTrafficMb = 512
          if (entity.cloudRateLimitHour == null) entity.cloudRateLimitHour = 300
          if (entity.cloudSessionTtl == null) entity.cloudSessionTtl = 7200
          if (entity.cloudTicketTtl == null) entity.cloudTicketTtl = 600
          if (entity.bucketEnabled == null) entity.bucketEnabled = 1
          if (entity.bucketSessionTtl == null) entity.bucketSessionTtl = 7200
          if (entity.bucketRateLimitHour == null) entity.bucketRateLimitHour = 300
          this.entity = entity
        } else {
          this.$message.error(resJson.msg)
        }
      })
    },
    settingFlagChange () {
      this.settingFlag = !this.settingFlag
      if (this.settingFlag) this.flagText = '修改设置信息'
      else this.flagText = '取消'
    },
    submit () {
      this.$http.post('/myauth/web/editConfig', this.entity).then(resJson => {
        if (resJson.success) {
          this.$message.success(resJson.msg)
        } else {
          this.$message.error(resJson.msg)
        }
      })
    }
  }
}
</script>
