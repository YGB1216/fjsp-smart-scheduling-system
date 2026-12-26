import { createRouter, createWebHistory } from 'vue-router'
import MainLayout from '../layout/MainLayout.vue'
import LoginView from '../views/LoginView.vue'
import DashboardView from '../views/DashboardView.vue'
import FactoryModelingView from '../views/FactoryModelingView.vue'
import OrdersView from '../views/OrdersView.vue'
import StaticScheduleView from '../views/StaticScheduleView.vue'
import InteractiveGanttView from '../views/InteractiveGanttView.vue'
import DynamicRescheduleView from '../views/DynamicRescheduleView.vue'
import BenchmarkExperimentView from '../views/BenchmarkExperimentView.vue'
import SystemAdminView from '../views/SystemAdminView.vue'

const routes = [
  { path: '/login', name: 'Login', component: LoginView, meta: { public: true } },
  {
    path: '/',
    component: MainLayout,
    redirect: '/dashboard',
    children: [
      { path: 'dashboard', name: 'Dashboard', component: DashboardView, meta: { title: '调度总览仪表盘' } },
      { path: 'factory', name: 'Factory', component: FactoryModelingView, meta: { title: '工厂建模与算例导入' } },
      { path: 'orders', name: 'Orders', component: OrdersView, meta: { title: '生产订单与工单管理' } },
      { path: 'static-schedule', name: 'StaticSchedule', component: StaticScheduleView, meta: { title: '智能静态排产引擎' } },
      { path: 'gantt', name: 'InteractiveGantt', component: InteractiveGanttView, meta: { title: '人机协同交互式甘特图' } },
      { path: 'reschedule', name: 'DynamicReschedule', component: DynamicRescheduleView, meta: { title: '异常仿真与低扰动重调度' } },
      { path: 'benchmarks', name: 'Benchmarks', component: BenchmarkExperimentView, meta: { title: 'MK01-MK10 对比实验' } },
      { path: 'admin', name: 'SystemAdmin', component: SystemAdminView, meta: { title: '用户权限与操作审计' } },
    ],
  },
]

const router = createRouter({
  history: createWebHistory(),
  routes,
})

router.beforeEach((to, _from, next) => {
  const token = localStorage.getItem('fjsp_token')
  if (!to.meta.public && !token) {
    next('/login')
  } else {
    next()
  }
})

export default router
