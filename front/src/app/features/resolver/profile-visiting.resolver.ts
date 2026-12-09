import {RedirectCommand, ResolveFn, Router} from '@angular/router';
import {inject} from "@angular/core";
import {WorkerService} from "../services/worker.service";
import {catchError, of} from "rxjs";
import { WorkerPublicFullProfile } from "../models/user.model";

/**
 * Loads the visited profile. A profile that is not public (banned, hidden, incomplete) answers 404,
 * except to admins and to its owner: the visitor then sees the error page (an old link, a favorite...).
 */
export const profileVisitingResolver: ResolveFn<WorkerPublicFullProfile | null> = (route) => {
  const workerService = inject(WorkerService);
  const router = inject(Router);
  const unavailable = new RedirectCommand(router.parseUrl('/not-found?what=profile'));
  const id = route.queryParamMap.get('id');

  if (!id) return unavailable;

  const cached = workerService.getCachedProfile(id);
  if (cached) return of(cached);

  return workerService.getProfile(id).pipe(
    catchError((err) => {
      if (err?.status === 404 || err?.status === 400) return of(unavailable);
      console.error('Could not load the profile', err);
      return of(null);
    })
  );
};
