import {Component, OnInit, ChangeDetectionStrategy} from '@angular/core';
import {InputLimits} from "../../utils/input-limits";
import {FormBuilder, FormGroup, ReactiveFormsModule, Validators} from '@angular/forms';
import {ActivatedRoute, Router} from '@angular/router';
import {IonText, ModalController} from '@ionic/angular';
import {IonButton, IonContent, IonIcon, IonInput, IonItem, IonSpinner} from "@ionic/angular";
import { AsyncPipe } from "@angular/common";
import {AuthService} from "../../services/auth.service";
import {ForgotPasswordComponent} from "../forgot-password/forgot-password.component";
import {LanguageManagerService} from "../../services/language-manager.service";

@Component({
    selector: 'app-reset-password',
    templateUrl: './reset-password.component.html',
    styleUrls: ['./reset-password.component.scss'],
    changeDetection: ChangeDetectionStrategy.Eager,
    imports: [
    IonContent,
    ReactiveFormsModule,
    IonItem,
    IonInput,
    IonButton,
    IonSpinner,
    IonIcon,
    AsyncPipe,
    IonText
]
})
export class ResetPasswordComponent implements OnInit {
  resetForm!: FormGroup;
  token: string | null = null;
  isLoading = false;
  isSuccess = false;
  errorMsg = '';

  constructor(
    private fb: FormBuilder,
    private route: ActivatedRoute,
    private authService: AuthService,
    private modalCtrl: ModalController,
    private router : Router,
    protected languageService : LanguageManagerService,
  ) {}

  ngOnInit() {
    this.token = this.route.snapshot.queryParamMap.get('resetToken');
    // /forgot-password (link of the "password changed" email): straight to the form that sends a new link
    if (!this.token && this.route.snapshot.data['forgot']) this.goToForgotPassword();

    this.resetForm = this.fb.group({
      newPassword: ['', [Validators.required, Validators.minLength(InputLimits.PASSWORD_MIN), Validators.maxLength(InputLimits.PASSWORD_MAX)]],
      confirmPassword: ['', [Validators.required]]
    }, { validators: this.passwordMatchValidator });
  }

  passwordMatchValidator(g: FormGroup) {
    return g.get('newPassword')?.value === g.get('confirmPassword')?.value ? null : { mismatch: true };
  }

  onSubmit() {
    if (this.resetForm.invalid || !this.token) return;

    this.isLoading = true;
    this.errorMsg = '';

    this.authService.confirmPasswordReset(this.token,this.resetForm.value.newPassword).subscribe({
      next: () => {
        this.isLoading = false;
        this.isSuccess = true;
      },
      error: (err) => {
        this.isLoading = false;
        this.errorMsg = this.languageService.msg(err?.status === 400 ? 'reset_error' : 'generic_error');
      }
    });
  }

  async goToForgotPassword() {
    const alert = await this.modalCtrl.create(
      {component : ForgotPasswordComponent},
    );

    await alert.present();
  }

  goToRoute(routePath: string) {
    this.router.navigateByUrl(routePath);
  }

}
