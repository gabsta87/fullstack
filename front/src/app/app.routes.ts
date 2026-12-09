import {Routes} from '@angular/router';
import {HomepageComponent} from './features/components/homepage/homepage.component';
import {ProfileComponent} from "./features/components/profile/profile.component";
import {authGuard} from "./features/guards/auth.guard";
import {galleryResolver} from "./features/resolver/gallery.resolver";
import {servicesResolver} from "./features/resolver/services.resolver";
import {profileManagementResolver} from "./features/resolver/profile-management.resolver";
import {accountResolver} from "./features/resolver/account.resolver";
import {workerOnlyGuard} from "./features/guards/worker-only.guard";
import {profileVisitingResolver} from "./features/resolver/profile-visiting.resolver";
import {geographicZonesResolver} from "./features/resolver/geographic-zones.resolver";
import {ResetPasswordComponent} from "./features/components/reset-password/reset-password.component";
import {adminOnlyGuard} from "./features/guards/admin-only.guard";
import {adminActiveGuard} from "./features/guards/admin-active.guard";
import {accountRedirectGuard} from "./features/guards/account-redirect-guard";
import {supportUserGuard} from "./features/guards/support-user.guard";

export const routes: Routes = [
  {
    path: '',
    resolve: {
      workers:      galleryResolver,
      allServices:  servicesResolver,
      locations:    geographicZonesResolver
    },
    children: [
      { path: 'home', component: HomepageComponent },
      { path: 'gallery', component: HomepageComponent },
      { path: '', redirectTo: 'home', pathMatch: 'full' }
    ]
  },
  { path: 'profile', component: ProfileComponent,
    resolve: {
      profile:      profileVisitingResolver,
      locations:    geographicZonesResolver,
      services:     servicesResolver,
  } },
  { path: 'account',
    // Pages for one role only are loaded on demand: visitors of the gallery do not download them
    loadComponent: () => import('./features/components/account/account.component').then(m => m.AccountComponent), canActivate: [authGuard],
    resolve: {
      profile:      accountResolver,
      locations:    geographicZonesResolver,
    } },
  { path: 'profile-management',
    loadComponent: () => import('./features/components/profile-management/profile-management.component').then(m => m.ProfileManagementComponent),
    resolve: {
      profile:    profileManagementResolver,
      services :  servicesResolver,
      locations:  geographicZonesResolver,
    }, canActivate: [authGuard, workerOnlyGuard] },
  { path: 'reset-password', component: ResetPasswordComponent },
  // Link of the "password changed" email: opens the forgot password form at once
  { path: 'forgot-password', component: ResetPasswordComponent, data: { forgot: true } },
  // Link of the city alert emails (no login)
  { path: 'city-alert/unsubscribe',
    loadComponent: () => import('./features/components/city-alert-unsubscribe/city-alert-unsubscribe.component').then(m => m.CityAlertUnsubscribeComponent) },
  // "Contact us": the Messages tab of the account page (visitors and advertisers write to the admins)
  { path: 'messages', children: [], canActivate: [authGuard, supportUserGuard] },
  { path: 'admin-dashboard',
    loadComponent: () => import('./features/components/admin-dashboard/admin-dashboard.component').then(m => m.AdminDashboardComponent), canActivate: [authGuard, adminOnlyGuard, adminActiveGuard],
  },
  // An admin's own account (email, password)
  { path: 'admin-account',
    loadComponent: () => import('./features/components/admin-account/admin-account.component').then(m => m.AdminAccountComponent), canActivate: [authGuard, adminOnlyGuard],
  },
  { path: 'account-router', canActivate: [authGuard, accountRedirectGuard], children: []},
  // Error page: a profile that is not public (?what=profile) or an unknown address
  { path: 'not-found',
    loadComponent: () => import('./features/components/not-found/not-found.component').then(m => m.NotFoundComponent) },

  { path: '**',
    loadComponent: () => import('./features/components/not-found/not-found.component').then(m => m.NotFoundComponent) },
];
