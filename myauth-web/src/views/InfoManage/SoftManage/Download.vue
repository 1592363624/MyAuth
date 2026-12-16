<template>
  <div class="download-page">
    <a-card class="download-card">
      <div class="download-header">
        <h1>软件下载中心</h1>
        <p>选择软件后查看版本并下载安装包</p>
      </div>
      <a-spin :spinning="loadingList">
        <template v-if="softwares.length > 0">
          <div class="soft-select">
            <span class="soft-select-label">选择软件</span>
            <a-select
              v-model="selectedSkey"
              style="flex:1"
              placeholder="请选择软件"
              show-search
              :filterOption="filterSoft"
              @change="handleSoftChange"
            >
              <a-select-option
                v-for="item in softwares"
                :key="item.skey"
                :value="item.skey"
              >{{ item.name }}</a-select-option>
            </a-select>
          </div>

          <template v-if="currentSoft">
            <div class="soft-meta">
              <a-tag :color="currentSoft.needLogin ? 'orange' : 'green'">
                {{ currentSoft.needLogin ? '需登录下载（使用该软件账号）' : '公开下载' }}
              </a-tag>
              <span
                v-if="isLoggedIn"
                class="login-state"
              >已登录：{{ loginInfo.user }}</span>
            </div>

            <a-table
              :columns="columns"
              :rowKey="record => record.ver"
              :dataSource="currentSoft.versions"
              :pagination="false"
              size="small"
              :bordered="true"
              :scroll="{ x: 760 }"
            >
              <span
                slot="fileSize"
                slot-scope="text"
              >{{ formatFileSize(text) }}</span>
              <span
                slot="updTime"
                slot-scope="text"
              >{{ formatTime(text) }}</span>
              <span
                slot="downloadCount"
                slot-scope="text"
              >{{ text || 0 }} 次</span>
              <span
                slot="action"
                slot-scope="text, record"
              >
                <a-button
                  type="primary"
                  size="small"
                  icon="download"
                  @click="handleDownload(record)"
                >{{ actionText }}</a-button>
              </span>
            </a-table>
          </template>
        </template>
        <a-empty
          v-else-if="!loadingList"
          description="暂无可下载的软件"
        />
      </a-spin>
    </a-card>

    <a-modal
      title="登录后下载"
      :visible="loginVisible"
      :confirmLoading="loginLoading"
      @ok="submitLogin"
      @cancel="loginVisible = false"
    >
      <a-alert
        type="info"
        show-icon
        style="margin-bottom:12px"
        :message="'请使用「' + (currentSoft ? currentSoft.name : '') + '」的账号登录'"
      />
      <a-form-model
        ref="loginForm"
        :model="loginForm"
        :rules="loginRules"
        :label-col="{span:5}"
        :wrapper-col="{span:18}"
      >
        <a-form-model-item
          label="账号"
          prop="user"
        >
          <a-input
            v-model="loginForm.user"
            autocomplete="off"
            placeholder="请输入账号"
          />
        </a-form-model-item>
        <a-form-model-item
          label="密码"
          prop="pass"
        >
          <a-input-password
            v-model="loginForm.pass"
            autocomplete="off"
            placeholder="密码与卡密二选一"
          />
        </a-form-model-item>
        <a-form-model-item
          label="卡密"
          prop="ckey"
        >
          <a-input
            v-model="loginForm.ckey"
            autocomplete="off"
            placeholder="使用密码登录时留空"
          />
        </a-form-model-item>
      </a-form-model>
    </a-modal>
  </div>
</template>

<script>
export default {
  data () {
    return {
      loadingList: false,
      softwares: [],
      selectedSkey: undefined,
      columns: [
        { title: '版本号', dataIndex: 'ver', align: 'center', width: 90 },
        { title: '安装包', dataIndex: 'fileName', align: 'center' },
        { title: '大小', dataIndex: 'fileSize', align: 'center', width: 100, scopedSlots: { customRender: 'fileSize' } },
        { title: '更新时间', dataIndex: 'updTime', align: 'center', width: 170, scopedSlots: { customRender: 'updTime' } },
        { title: '下载次数', dataIndex: 'downloadCount', align: 'center', width: 90, scopedSlots: { customRender: 'downloadCount' } },
        { title: '操作', dataIndex: 'action', align: 'center', width: 130, scopedSlots: { customRender: 'action' } }
      ],
      loginVisible: false,
      loginLoading: false,
      loginForm: { user: '', pass: '', ckey: '' },
      loginRules: {
        user: [{ required: true, message: '请输入账号' }]
      },
      loginInfo: null,
      pendingVersion: null
    }
  },
  computed: {
    currentSoft () {
      return this.softwares.find(s => s.skey === this.selectedSkey) || null
    },
    isLoggedIn () {
      if (!this.currentSoft || !this.loginInfo) {
        return false
      }
      return this.loginInfo.skey === this.currentSoft.skey &&
        this.loginInfo.expireTime > Math.floor(Date.now() / 1000)
    },
    actionText () {
      if (!this.currentSoft || !this.currentSoft.needLogin) {
        return '下载'
      }
      return this.isLoggedIn ? '下载' : '登录后下载'
    }
  },
  created () {
    this.loadSoftwares(this.$route.query.skey)
  },
  methods: {
    filterSoft (input, option) {
      return (
        option.componentOptions.children[0].text.toLowerCase().indexOf(input.toLowerCase()) >= 0
      )
    },
    loadSoftwares (skey) {
      this.loadingList = true
      this.$http.get('/myauth/dl/softwares').then(resJson => {
        this.loadingList = false
        if (resJson && resJson.success) {
          this.softwares = resJson.result || []
          if (skey && this.softwares.some(s => s.skey === skey)) {
            this.selectedSkey = skey
          } else if (this.softwares.length > 0) {
            this.selectedSkey = this.softwares[0].skey
          }
          this.restoreLoginInfo(this.selectedSkey)
        } else {
          this.$message.error((resJson && (resJson.msg || resJson.Msg)) || '获取软件列表失败')
        }
      }).catch(() => {
        this.loadingList = false
        this.$message.error('获取软件列表失败，请稍后重试')
      })
    },
    handleSoftChange (skey) {
      this.restoreLoginInfo(skey)
    },
    restoreLoginInfo (skey) {
      // 登录态按软件缓存在 sessionStorage：只存 ticket/用户名/过期时间，不存密码
      try {
        const raw = sessionStorage.getItem('myauth_dl_login_' + skey)
        if (raw) {
          const info = JSON.parse(raw)
          if (info && info.expireTime && info.expireTime > Math.floor(Date.now() / 1000)) {
            this.loginInfo = { skey, user: info.user, ticket: info.ticket, expireTime: info.expireTime }
          }
        }
      } catch (e) {
        // ignore storage errors
      }
    },
    handleDownload (record) {
      if (!this.currentSoft) {
        return
      }
      if (!this.currentSoft.needLogin) {
        this.startDownload(record.downloadUrl)
        return
      }
      if (!this.isLoggedIn) {
        this.pendingVersion = record
        this.loginForm = { user: '', pass: '', ckey: '' }
        this.loginVisible = true
        return
      }
      this.startDownload(record.downloadUrl + '?ticket=' + encodeURIComponent(this.loginInfo.ticket))
    },
    submitLogin () {
      this.$refs.loginForm.validate(valid => {
        if (!valid) {
          return
        }
        if (!this.loginForm.pass && !this.loginForm.ckey) {
          this.$message.warning('密码和卡密不能都为空')
          return
        }
        const skey = this.currentSoft ? this.currentSoft.skey : ''
        this.loginLoading = true
        this.$http.post('/myauth/dl/login', {
          skey,
          user: this.loginForm.user.trim(),
          pass: this.loginForm.pass,
          ckey: this.loginForm.ckey
        }).then(resJson => {
          this.loginLoading = false
          if (resJson && resJson.success) {
            const result = resJson.result || {}
            this.loginInfo = { skey, user: result.user, ticket: result.ticket, expireTime: result.expireTime }
            try {
              sessionStorage.setItem('myauth_dl_login_' + skey, JSON.stringify({
                user: result.user,
                ticket: result.ticket,
                expireTime: result.expireTime
              }))
            } catch (e) {
              // ignore storage errors
            }
            this.loginVisible = false
            this.$message.success('登录成功，开始下载')
            const version = this.pendingVersion
            this.pendingVersion = null
            if (version) {
              this.startDownload(version.downloadUrl + '?ticket=' + encodeURIComponent(result.ticket))
            }
          } else {
            this.$message.error((resJson && (resJson.msg || resJson.Msg)) || '登录失败')
          }
        }).catch(() => {
          this.loginLoading = false
          this.$message.error('登录失败，请稍后重试')
        })
      })
    },
    startDownload (url) {
      if (!url) {
        return
      }
      let target = url
      if (!/^https?:\/\//i.test(target)) {
        target = window.location.origin + (target.startsWith('/') ? target : '/' + target)
      }
      window.location.href = target
    },
    formatFileSize (bytes) {
      const size = Number(bytes || 0)
      if (size < 1024) {
        return size + ' B'
      }
      if (size < 1024 * 1024) {
        return (size / 1024).toFixed(1) + ' KB'
      }
      if (size < 1024 * 1024 * 1024) {
        return (size / 1024 / 1024).toFixed(1) + ' MB'
      }
      return (size / 1024 / 1024 / 1024).toFixed(2) + ' GB'
    },
    formatTime (nS) {
      return this.TimeHelper.getFormatDate(nS)
    }
  }
}
</script>

<style lang="less" scoped>
.download-page {
  min-height: 100vh;
  padding: 40px 16px;
  background: #f0f2f5;
  display: flex;
  justify-content: center;
  align-items: flex-start;

  .download-card {
    width: 100%;
    max-width: 880px;
  }

  .download-header {
    margin-bottom: 20px;
    text-align: center;

    h1 {
      margin-bottom: 6px;
      font-size: 24px;
      font-weight: 600;
    }

    p {
      margin-bottom: 0;
      color: #888;
    }
  }

  .soft-select {
    display: flex;
    align-items: center;
    margin-bottom: 16px;

    .soft-select-label {
      margin-right: 12px;
      white-space: nowrap;
      color: #666;
    }
  }

  .soft-meta {
    margin-bottom: 12px;

    .login-state {
      margin-left: 8px;
      color: #52c41a;
    }
  }
}

@media (max-width: 480px) {
  .download-page {
    padding: 16px 8px;

    /deep/ .ant-card-body {
      padding: 16px 12px;
    }

    .download-header h1 {
      font-size: 20px;
    }
  }
}
</style>
