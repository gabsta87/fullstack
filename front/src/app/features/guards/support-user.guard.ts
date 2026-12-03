import {CanActivateFn, Router} from '@angular/router';
import {inject} from '@angular/core';
import {catchError, map, of} from 'rxjs';
import {AuthService} from '../services/auth.service';
import {SupportService} from '../services/support.service';
import {UserRole} from '../models/roles';

/**
 * /messages (the header's link, older links) opens the Messages tab of the account page:
 * visitors and advertisers write to the admins there, admins talk with each other there.
 */
export const supportUserGuard: CanActivateFn = () => {
  const authService = inject(AuthService);
  const router = inject(Router);

  const decide = () => {
    const role = authService.getUser()?.role;
    if (authService.isAdmin) return router.parseUrl('/admin-account?tab=messages');
    if (!SupportService.canWrite(role)) return router.parseUrl('/');
    return router.parseUrl(role === UserRole.WORKER ? '/profile-management?tab=messages' : '/account?tab=messages');
  };

  if (authService.getUser()) return decide();

  // Page reload: the account is known once the session is checked
  return authService.checkSession().pipe(
    map(() => decide()),
    catchError(() => of(router.parseUrl('/')))
  );
};
