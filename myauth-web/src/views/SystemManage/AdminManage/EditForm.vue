<template>
  <a-modal
    :title="this.title"
    width="600px"
    :visible="visible"
    :confirmLoading="confirmLoading"
    @ok="handleSubmit"
    @cancel="()=>{this.visible=false}"
  >
    <a-spin :spinning="confirmLoading">
      <a-form-model
        ref="form"
        :model="entity"
        :rules="rules"
        v-bind="layout"
      >
        <a-form-model-item
          label="账号"
          prop="user"
          v-if="!this.entity.id"
        >
          <a-input
            v-model="entity.user"
            autocomplete="off"
          />
        </a-form-model-item>
        <a-form-model-item
          label="QQ"
          prop="qq"
        >
          <a-input
            v-model="entity.qq"
            autocomplete="off"
          />
        </a-form-model-item>
        <a-form-model-item
          label="密码"
          prop="pass"
        >
          <a-input
            v-model="entity.pass"
            autocomplete="off"
          />
        </a-form-model-item>

        <a-form-model-item
          label="管理软件"
          prop="fromSoftId"
          extra="可多选；不选表示 0 个软件，该管理员不能管理任何软件"
        >
          <a-select
            v-model="entity.fromSoftId"
            mode="multiple"
            allowClear
            showSearch
            optionFilterProp="label"
            :filterOption="filterOption"
            placeholder="可多选，或不选"
          >
            <a-select-option
              v-for="item in softListEx"
              :key="item.id"
              :value="item.id + ''"
              :label="item.name"
            >{{ item.name }}</a-select-option>
          </a-select>
        </a-form-model-item>

        <a-form-model-item
          label="角色"
          prop="role"
        >
          <a-select
            v-model="entity.role"
            allowClear
            showSearch
            :filterOption="filterOption"
            placeholder="角色"
          >
            <a-select-option
              v-for="item in roleList"
              :key="item.id"
            >{{ item.name }}</a-select-option>
          </a-select>
        </a-form-model-item>
        <a-form-model-item
          label="账户余额"
          prop="money"
        >
          <a-input
            v-model="entity.money"
            autocomplete="off"
          />
        </a-form-model-item>
        <a-form-model-item
          label="状态"
          prop="status"
        >
          <a-select v-model="entity.status">
            <a-select-option :key="1">正常</a-select-option>
            <a-select-option :key="0">禁用</a-select-option>
          </a-select>
        </a-form-model-item>
      </a-form-model>
    </a-spin>
  </a-modal>
</template>

<script>
export default {
  props: {
    afterSubmit: {
      type: Function,
      default: null
    },
    /** 行为，1新增，2更新 */
    behaviorType: {
      type: Number,
      default: 1
    }
  },
  data () {
    return {
      layout: {
        labelCol: { span: 5 },
        wrapperCol: { span: 18 }
      },
      visible: false,
      confirmLoading: false,
      entity: {},
      rules: {
        user: [{ required: true, message: '必填' }],
        pass: [{ required: true, message: '必填' }],
        role: [{ required: true, message: '必填' }],
        status: [{ required: true, message: '必填' }]
      },
      softListEx: [],
      roleList: [],
      title: '',
      softId: null
    }
  },
  mounted () {
  },
  methods: {
    init () {
      this.visible = true
      this.entity = {}
      // Vue 2 对后续新增属性不响应式，必须先用 $set 初始化多选值
      this.$set(this.entity, 'fromSoftId', [])
      this.$nextTick(() => {
        this.$refs.form.clearValidate()
      })
      this.getSoftListEx()
      setTimeout(() => {
        this.getRoleListEx()
      }, 200)
    },
    openForm (id, title) {
      this.init()
      if (id) {
        this.$http.post('/myauth/web/getAdmin', { id }).then(resJson => {
          if (resJson.success) {
            this.entity = resJson.result
            const raw = this.entity.fromSoftId
            this.$set(this.entity, 'fromSoftId', raw ? String(raw).split(',').filter(item => item !== '') : [])
          } else {
            this.$message.error(resJson.msg)
          }
        })
      }
      if (title) {
        this.title = title
      }
    },
    handleSubmit () {
      this.$refs.form.validate(valid => {
        if (!valid) {
          return
        }
        const url = this.behaviorType == 1 ? '/myauth/web/addAdmin' : this.behaviorType == 2 ? '/myauth/web/updAdmin' : ''
        const softValue = this.entity.fromSoftId
        const softIds = Array.isArray(softValue) ? softValue : (softValue ? String(softValue).split(',') : [])
        this.entity.fromSoftId = softIds
          .map(item => String(item))
          .filter(item => item !== '')
          .join(',')
        this.confirmLoading = true
        if (url) {
          this.$http.post(url, this.entity).then(resJson => {
            this.confirmLoading = false

            if (resJson.success) {
              this.$message.success(resJson.msg)
              this.afterSubmit()
              this.visible = false
            } else {
              this.$message.error(resJson.msg)
            }
          })
        }
      })
    },
    getSoftListEx (name = '') {
      this.$http.post('/myauth/web/getSoftListEx', { name }).then(resJson => {
        if (resJson.success) {
          this.softListEx = resJson.result
          // 不默认选软件：允许创建 0 个软件的管理员
        } else {
          this.$message.error(resJson.msg)
          console.error(resJson)
        }
      })
    },
    getRoleListEx (name = '') {
      this.$http.post('/myauth/web/getRoleListEx', { name }).then(resJson => {
        if (resJson.success) {
          this.roleList = resJson.result
          if (resJson.result.length > 0) {
            // this.entity.role = resJson.result[0].id
          }
        } else {
          this.$message.error(resJson.msg)
          console.error(resJson)
        }
      })
    },
    softChange () {
      this.getRoleListEx()
    },
    filterOption (input, option) {
      return (
        option.componentOptions.children[0].text.toLowerCase().indexOf(input.toLowerCase()) >= 0
      )
    }
  }
}
</script>
