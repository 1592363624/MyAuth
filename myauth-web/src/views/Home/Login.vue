<template>
  <div class="main">
    <a-spin :spinning="loading">
      <a-form
        id="formLogin"
        class="user-layout-login"
        ref="formLogin"
        :form="form"
        @submit="handleSubmit"
      >
        <a-tabs
          :activeKey="customActiveKey"
          :tabBarStyle="{ textAlign: 'center', borderBottom: 'unset' }"
          @change="handleTabClick"
        >
          <a-tab-pane
            key="tab1"
            tab="管理员登录"
          >
            <a-form-item>
              <a-input
                size="large"
                type="text"
                placeholder="请输入用户名"
                v-decorator="['user', { rules: [{ required: true, message: '请输入用户名' }] }]"
              >
                <a-icon
                  slot="prefix"
                  type="user"
                  :style="{ color: 'rgba(0,0,0,.25)' }"
                />
              </a-input>
            </a-form-item>

            <a-form-item>
              <a-input-password
                size="large"
                placeholder="请输入密码"
                v-decorator="['pass', { rules: [{ required: true, message: '请输入密码' }] }]"
              >
                <a-icon
                  slot="prefix"
                  type="lock"
                  :style="{ color: 'rgba(0,0,0,.25)' }"
                />
              </a-input-password>
            </a-form-item>
            <a-form-item>
              <a-checkbox v-decorator="['savePwd', { valuePropName: 'checked' }]">记住密码</a-checkbox>
              <a-tooltip>
                <span slot="title">
                  自助暂未开放，请联系管理员进行密码重置
                </span>
                <a-button
                  type="link"
                  icon="question-circle"
                  style="color:rgb(84,84,86);margin-left:45%"
                >
                  忘记密码
                </a-button>
              </a-tooltip>
            </a-form-item>
          </a-tab-pane>
          <a-tab-pane
            key="tab2"
            tab="用户登录"
          >
            <a-radio-group v-model="userAccountType" buttonStyle="solid" style="margin-bottom:18px">
              <a-radio-button value="site">网站账号</a-radio-button>
              <a-radio-button value="soft">软件账号</a-radio-button>
              <a-radio-button value="admin">管理员账号</a-radio-button>
            </a-radio-group>
            <a-form-item v-if="userAccountType !== 'soft'">
              <a-input
                size="large"
                :placeholder="userAccountType === 'admin' ? '请输入管理员账号' : '请输入网站账号'"
                v-model="userForm.username"
              >
                <a-icon slot="prefix" type="user" :style="{ color: 'rgba(0,0,0,.25)' }" />
              </a-input>
            </a-form-item>
            <a-form-item v-if="userAccountType === 'soft'">
              <a-select
                size="large"
                v-model="userForm.skey"
                allowClear
                showSearch
                :filterOption="filterSoftOption"
                placeholder="请选择软件"
              >
                <a-select-option
                  v-for="item in softList"
                  :key="item.skey"
                  :value="item.skey"
                >{{ item.name }}</a-select-option>
              </a-select>
            </a-form-item>
            <a-form-item v-if="userAccountType === 'soft'">
              <a-input
                size="large"
                type="text"
                placeholder="请输入软件账号"
                v-model="userForm.user"
              >
                <a-icon
                  slot="prefix"
                  type="user"
                  :style="{ color: 'rgba(0,0,0,.25)' }"
                />
              </a-input>
            </a-form-item>
            <a-form-item v-if="userAccountType !== 'soft'">
              <a-input-password
                size="large"
                placeholder="请输入密码"
                v-model="userForm.pass"
              >
                <a-icon slot="prefix" type="lock" :style="{ color: 'rgba(0,0,0,.25)' }" />
              </a-input-password>
            </a-form-item>
            <a-form-item v-if="userAccountType === 'soft'">
              <a-input
                size="large"
                placeholder="密码（或下方填卡密）"
                v-model="userForm.pass"
              >
                <a-icon
                  slot="prefix"
                  type="lock"
                  :style="{ color: 'rgba(0,0,0,.25)' }"
                />
              </a-input>
            </a-form-item>
            <a-form-item v-if="userAccountType === 'soft'">
              <a-input
                size="large"
                type="text"
                placeholder="卡密（与密码二选一）"
                v-model="userForm.ckey"
              >
                <a-icon
                  slot="prefix"
                  type="key"
                  :style="{ color: 'rgba(0,0,0,.25)' }"
                />
              </a-input>
            </a-form-item>
            <a-form-item style="margin-top:8px">
              <a-button
                size="large"
                type="primary"
                class="login-button"
                :loading="userLoading"
                @click="handleUserLogin"
              >登录并管理配置桶</a-button>
              <a-button
                v-if="userAccountType !== 'admin'"
                size="large"
                class="login-button"
                @click="userAccountType === 'site' ? (siteRegVisible = true) : hanldleRegist()"
              >注册账号</a-button>
            </a-form-item>
            <p class="user-login-tip">用户账号登录后只进入自己的配置桶，不会进入后台管理；网站账号无需关联软件；管理员账号使用后台管理员账号密码登录。</p>
          </a-tab-pane>
        </a-tabs>

        <a-form-item
          v-if="customActiveKey === 'tab1'"
          style="margin-top:24px"
        >
          <a-button
            size="large"
            type="primary"
            htmlType="submit"
            class="login-button"
          >登录</a-button>
          <a-tooltip>
            <div slot="title">
              <a-button
                type="link"
                icon="search"
                @click="hanldleStorage"
              >
                查询额外存储信息
              </a-button><br />
              <a-button
                type="link"
                icon="edit"
                @click="hanldleUserSearch"
              >
                信息查询
              </a-button><br />
              <a-button
                type="link"
                icon="edit"
                @click="hanldleSelfUnbind"
              >
                自助解绑
              </a-button><br />
              <a-button
                type="link"
                icon="user-add"
                @click="hanldleRegist"
              >
                自助账号注册
              </a-button><br />
              <a-button
                type="link"
                icon="edit"
                @click="hanldleChangeUser"
              >
                自助账号修改
              </a-button><br />
              <a-button
                type="link"
                icon="edit"
                @click="hanldleSelfPassCard"
              >
                自助使用卡密
              </a-button>
            </div>
            <a-button
              size="large"
              class="login-button"
            >自助功能</a-button>
          </a-tooltip>
        </a-form-item>
      </a-form>

      <change-user ref="editForm"></change-user>
      <regist-user ref="register"></regist-user>
      <user-info-search ref="userSearch"></user-info-search>
      <storage-search ref="storageSearch"></storage-search>
      <self-pass-card ref="selfPassCard"></self-pass-card>
      <self-Unbind ref="selfUnbind"></self-Unbind>

      <a-modal
        title="注册网站账号"
        :visible="siteRegVisible"
        :confirmLoading="siteRegLoading"
        @ok="doSiteRegister"
        @cancel="siteRegVisible = false"
      >
        <a-form-model :model="siteReg" :label-col="{span:5}" :wrapper-col="{span:17}">
          <a-form-model-item label="账号"><a-input v-model="siteReg.username" placeholder="3-64 位字母数字" /></a-form-model-item>
          <a-form-model-item label="密码"><a-input-password v-model="siteReg.pass" placeholder="至少 6 位" /></a-form-model-item>
          <a-form-model-item label="昵称"><a-input v-model="siteReg.nickname" placeholder="选填" /></a-form-model-item>
        </a-form-model>
      </a-modal>
    </a-spin>
  </div>
</template>

<script>
import TokenCache from '@/utils/cache/TokenCache'
import ChangeUser from '@/views/Home/ChangeUser'
import RegistUser from '@/views/Home/RegistUser'
import UserInfoSearch from '@/views/Home/UserInfoSearch'
import StorageSearch from '@/views/Home/StorageSearch'
import SelfPassCard from '@/views/Home/SelfPassCard'
import SelfUnbind from '@/views/Home/SelfUnbind'
export default {
  components: {
    ChangeUser,
    RegistUser,
    UserInfoSearch,
    StorageSearch,
    SelfPassCard,
    SelfUnbind
  },
  data () {
    return {
      loading: false,
      userLoading: false,
      customActiveKey: 'tab1',
      userAccountType: 'site',
      userForm: { username: '', skey: '', user: '', pass: '', ckey: '' },
      siteRegVisible: false,
      siteRegLoading: false,
      siteReg: { username: '', pass: '', nickname: '' },
      softList: [],
      form: this.$form.createForm(this)
    }
  },
  mounted () {
    this.loadSoftList()
    const userName = localStorage.getItem('user')
    const password = localStorage.getItem('pass')
    if (userName && password) {
      this.form.setFieldsValue({ user: userName, pass: password, savePwd: true })
    }
    if (this.$route.query.skey) {
      this.userForm.skey = this.$route.query.skey
    }
  },
  methods: {
    handleTabClick (key) {
      this.customActiveKey = key
      // this.form.resetFields()
    },
    loadSoftList () {
      this.$http.get('/myauth/web/getSoftListSimple').then(res => {
        if (res && res.success) this.softList = res.result || []
      })
    },
    filterSoftOption (input, option) {
      return option.componentOptions.children[0].text.toLowerCase().indexOf(input.toLowerCase()) >= 0
    },
    hanldleChangeUser () {
      this.$refs.editForm.openForm()
    },
    hanldleRegist () {
      this.$refs.register.openForm()
    },
    hanldleUserSearch () {
      this.$refs.userSearch.openForm()
    },
    hanldleStorage () {
      this.$refs.storageSearch.openForm()
    },
    hanldleSelfPassCard () {
      this.$refs.selfPassCard.openForm()
    },
    hanldleSelfUnbind () {
      this.$refs.selfUnbind.openForm()
    },
    handleSubmit (e) {
      e.preventDefault()
      // 用户账号登录使用独立字段，避免使用管理员表单的校验规则
      if (this.customActiveKey === 'tab2') {
        this.handleUserLogin()
        return
      }

      this.form.validateFields((errors, values) => {
        // 校验成功
        if (!errors) {
          this.loading = true
          this.$http.post('/myauth/web/login', values).then(resJson => {
            this.loading = false

            if (resJson.success) {
              TokenCache.setToken(resJson.result.token)
              localStorage.setItem('userInfo', JSON.stringify(resJson.result))
              // 保存密码
              if (values.savePwd) {
                localStorage.setItem('user', values.user)
                localStorage.setItem('pass', values.pass)
              } else {
                localStorage.removeItem('user')
                localStorage.removeItem('pass')
              }
              this.$router.push({ path: '/' })
            } else {
              this.$message.error(resJson.msg)
              console.info('请求失败', resJson)
            }
          })
        }
      })
    },
    handleUserLogin () {
      const form = this.userForm
      let url = this.userAccountType === 'admin' ? '/bucket/login/admin' : '/bucket/login/site'
      let body = { username: form.username, pass: form.pass }
      if (this.userAccountType === 'soft') {
        if (!form.skey || !form.user) {
          this.$message.warning('请选择软件并填写账号')
          return
        }
        if (!form.pass && !form.ckey) {
          this.$message.warning('密码和卡密至少填写一项')
          return
        }
        url = '/bucket/login/soft'
        body = { skey: form.skey, user: form.user, pass: form.pass, ckey: form.ckey }
      } else if (!form.username || !form.pass) {
        this.$message.warning('请填写账号和密码')
        return
      }
      this.userLoading = true
      this.$http.post('/myauth' + url, body).then(res => {
        this.userLoading = false
        if (res && res.success) {
          const result = res.result || {}
          sessionStorage.setItem('bucketSession', JSON.stringify({
            token: result.token,
            accountType: result.accountType,
            user: result.user,
            expireTime: result.expireTime
          }))
          this.$message.success('登录成功，已为你打开配置桶')
          this.$router.push({ path: '/Bucket/manage' })
        } else {
          this.$message.error((res && res.msg) || '登录失败')
        }
      }).catch(() => { this.userLoading = false })
    },
    doSiteRegister () {
      if (!this.siteReg.username || !this.siteReg.pass) {
        this.$message.warning('请填写账号和密码')
        return
      }
      this.siteRegLoading = true
      this.$http.post('/myauth/bucket/register', this.siteReg).then(res => {
        this.siteRegLoading = false
        if (res && res.success) {
          this.siteRegVisible = false
          this.$message.success('注册成功，请登录')
          this.userForm.username = this.siteReg.username
        } else {
          this.$message.error((res && res.msg) || '注册失败')
        }
      }).catch(() => { this.siteRegLoading = false })
    }
  }
}
</script>

<style lang="less" scoped>
.user-login-tip {
  color: rgba(0, 0, 0, 0.45);
  font-size: 12px;
  line-height: 1.6;
  margin-top: -8px;
}

.user-layout-login {
  label {
    font-size: 14px;
  }

  .getCaptcha {
    display: block;
    width: 100%;
    height: 40px;
  }

  .forge-password {
    font-size: 14px;
  }

  button.login-button {
    margin: 5%;
    padding: 0 15px;
    font-size: 16px;
    height: 40px;
    width: 40%;
  }

  .user-login-other {
    text-align: left;
    margin-top: 24px;
    line-height: 22px;

    .item-icon {
      font-size: 24px;
      color: rgba(0, 0, 0, 0.2);
      margin-left: 16px;
      vertical-align: middle;
      cursor: pointer;
      transition: color 0.3s;

      &:hover {
        color: #1890ff;
      }
    }

    .register {
      float: right;
    }
  }
}
</style>
