import {CanActivateFn, Router} from '@angular/router';
import {inject} from '@angular/core';
import {catchError, map, of} from 'rxjs';
import {AuthService} from '../services/auth.service';
import {SupportService} from '../services/support.service';

/**
 * The messages page is for visitors and advertisers (they write to the admins).
 * Admins answer from the dashboard: they are sent there.
 */
export const supportUserGuard: CanActivateFn = () => {
  const authService = inject(AuthService);
  const router = inject(Router);

  const decide = () => SupportService.canWrite(authService.getUser()?.role)
    ? true
    : router.parseUrl(authService.isAdmin ? '/admin-dashboard' : '/');

  if (authService.getUser()) return decide();

  // Page reload: the account is known once the session is checked
  return authService.checkSession().pipe(
    map(() => decide()),
    catchError(() => of(router.parseUrl('/')))
  );
};
