// eslint-disable-next-line
import { UserLayout, PageView } from '@/layouts'

/**
 * 基础路由
 * @type { *[] }
 */
export const constantRouterMap = [
  {
    path: '/Home',
    component: UserLayout,
    redirect: '/Home/Login',
    hidden: true,
    children: [
      {
        path: '/Home/Login',
        name: 'Login',
        component: () => import('@/views/Home/Login')
      }
    ]
  },
  {
    path: '/404',
    component: () => import('@/views/exception/404')
  },
  // 更新日志
  {
    path: '/Soft/getUpdateLog/',
    name: 'UpdateLog',
    component: () => import('@/views/InfoManage/SoftManage/UpdateLog')
  },
  // 软件下载（公开页面）
  {
    path: '/Soft/download',
    name: 'Download',
    component: () => import('@/views/InfoManage/SoftManage/Download')
  },
  // 配置云：登录用户跨设备同步配置（公开页面，内部自行校验 token）
  {
    path: '/Cloud/config',
    name: 'ConfigCenter',
    component: () => import('@/views/Cloud/ConfigCenter')
  },
  // 配置桶：用户编辑管理员分配给自己的配置文档（网站账号 / 管理员账号 / 软件账号均可）
  {
    path: '/Bucket/manage',
    name: 'BucketManage',
    component: () => import('@/views/Bucket/Manage')
  }
]
