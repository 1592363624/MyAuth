<template>
  <div
    id="userLayout"
    :class="['user-layout-wrapper', device]"
  >
    <div class="container">
      <div class="top">
        <div class="header">
          <a href="/">
            <img
              src="/logo.png"
              class="logo"
              alt="logo"
            />
            <span class="title">{{ settings.projectName }}</span>
          </a>
        </div>
        <pre class="desc">{{ settings.slogan }}</pre>
      </div>

      <route-view></route-view>

      <div class="footer">
        <div class="links">
          <a
            href="https://beian.miit.gov.cn/"
            target="_blank"
          >{{ settings.internetContentProvider }}</a>
        </div>
        <div class="copyright">
          Powered by <a href="https://www.myauthx.cn/" target="_blank" title="Server By Daen,Lonely | Web By Shine">MyAuth</a> | Copyright
          <a-icon type="copyright" /><span> {{ settings.copyright }} | {{ settings.projectName }}</span>
        </div>
      </div>
    </div>
  </div>
</template>

<script>
import RouteView from './RouteView'
import { mixinDevice } from '@/utils/mixin'

export default {
  name: 'UserLayout',
  components: { RouteView },
  mixins: [mixinDevice],
  data () {
    return {
      settings: { slogan: '如果你看到本句话，那说明网站自定义配置未生效，请刷新，直至本句话消失或被替换\r\nMyAuth QQ交流群：1016357430' }
    }
  },
  mounted () {
    const serverConfigJson = localStorage.getItem('serverConfig')
    if (serverConfigJson) {
      this.settings = JSON.parse(serverConfigJson)
    }
    document.body.classList.add('userLayout')
  },
  beforeDestroy () {
    document.body.classList.remove('userLayout')
  },
  methods: {

  }
}
</script>

<style lang="less" scoped>
#userLayout.user-layout-wrapper {
  height: 100%;

  &.mobile {
    .container {
      padding: 64px 0 112px;

      .main {
        max-width: 100%;
        width: 98%;
      }
    }
  }

  .container {
    width: 100%;
    min-height: 100%;
    background: #f0f2f5 url(~@/assets/background.svg) no-repeat 50%;
    background-size: 100%;
    padding: 110px 0 144px;
    position: relative;

    a {
      text-decoration: none;
    }

    .top {
      text-align: center;

      .header {
        height: 44px;
        line-height: 44px;

        .badge {
          position: absolute;
          display: inline-block;
          line-height: 1;
          vertical-align: middle;
          margin-left: -12px;
          margin-top: -10px;
          opacity: 0.8;
        }

        .logo {
          height: 44px;
          vertical-align: top;
          margin-right: 16px;
          border-style: none;
        }

        .title {
          font-size: 33px;
          color: rgba(0, 0, 0, 0.85);
          font-family: Avenir, 'Helvetica Neue', Arial, Helvetica, sans-serif;
          font-weight: 600;
          position: relative;
          top: 2px;
        }
      }
      .desc {
        font-size: 14px;
        color: rgba(0, 0, 0, 0.45);
        margin-top: 12px;
        margin-bottom: 40px;
      }
    }

    .main {
      min-width: 260px;
      width: 368px;
      max-width: calc(100vw - 24px);
      margin: 0 auto;
    }

    .footer {
      position: absolute;
      width: 100%;
      bottom: 0;
      padding: 0 16px;
      margin: 48px 0 24px;
      text-align: center;

      .links {
        margin-bottom: 8px;
        font-size: 14px;
        a {
          color: rgba(0, 0, 0, 0.45);
          transition: all 0.3s;
          &:not(:last-child) {
            margin-right: 40px;
          }
        }
      }
      .copyright {
        color: rgba(0, 0, 0, 0.45);
        font-size: 14px;
      }
    }
  }
}
</style>
