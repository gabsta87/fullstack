import {CanActivateFn, Router} from '@angular/router';
import {inject} from '@angular/core';
import {AuthService} from '../services/auth.service';

/**
 * After adminOnlyGuard (the session is known): an admin without a pseudonym reaches only their account, where they
 * choose one. Same rule on the server (the admin area answers 403 until then).
 */
export const adminActiveGuard: CanActivateFn = () => {
  const authService = inject(AuthService);
  return authService.isActiveAdmin ? true : inject(Router).parseUrl('/admin-account?tab=account');
};
