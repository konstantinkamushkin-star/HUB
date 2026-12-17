import {
  Controller,
  Post,
  Body,
  HttpCode,
  HttpStatus,
  UseGuards,
  Get,
  Request,
  Patch,
  Headers,
} from '@nestjs/common';
import { ApiTags, ApiOperation, ApiResponse, ApiBearerAuth } from '@nestjs/swagger';
import { Throttle } from '@nestjs/throttler';
import { AuthService } from './auth.service';
import { RegisterDto } from './dto/register.dto';
import { LoginDto } from './dto/login.dto';
import { RefreshTokenDto } from './dto/refresh-token.dto';
import { LogoutDto } from './dto/logout.dto';
import { ForgotPasswordDto } from './dto/forgot-password.dto';
import { VerifyResetCodeDto } from './dto/verify-reset-code.dto';
import { ResetPasswordDto } from './dto/reset-password.dto';
import { ChangePasswordDto } from './dto/change-password.dto';
import { UpdateProfileDto } from './dto/update-profile.dto';
import { AppleAuthDto } from './dto/apple-auth.dto';
import { GoogleAuthDto } from './dto/google-auth.dto';
import { OAuthCompleteSignupDto } from './dto/oauth-complete-signup.dto';
import {
  OAuthLinkConfirmDto,
  OAuthLinkSendCodeDto,
} from './dto/oauth-link.dto';
import { OAuthUnlinkDto } from './dto/oauth-unlink.dto';
import { ConfirmEmailChangeDto } from './dto/confirm-email-change.dto';
import { JwtAuthGuard } from './guards/jwt-auth.guard';
import { Public } from './decorators/public.decorator';

/** Prefer body.accessToken; fall back to Authorization Bearer for single-device revoke. */
function accessTokenFromLogoutRequest(
  dto: LogoutDto,
  authorization?: string,
): string | undefined {
  const fromBody = dto.accessToken?.trim();
  if (fromBody) return fromBody;
  const header = authorization?.trim();
  if (!header) return undefined;
  const m = /^Bearer\s+(.+)$/i.exec(header);
  return m?.[1]?.trim() || undefined;
}

@ApiTags('auth')
@Controller('auth')
export class AuthController {
  constructor(private readonly authService: AuthService) {}

  @Post('register')
  @Public()
  @Throttle({ default: { limit: 5, ttl: 60_000 } })
  @ApiOperation({ summary: 'Register a new user' })
  @ApiResponse({ status: 201, description: 'User successfully registered' })
  @ApiResponse({ status: 400, description: 'User already exists' })
  async register(@Body() registerDto: RegisterDto) {
    return this.authService.register(registerDto);
  }

  @Post('login')
  @Public()
  @Throttle({ default: { limit: 5, ttl: 60_000 } })
  @HttpCode(HttpStatus.OK)
  @ApiOperation({ summary: 'Login user' })
  @ApiResponse({ status: 200, description: 'User successfully logged in' })
  @ApiResponse({ status: 401, description: 'Invalid credentials' })
  async login(@Body() loginDto: LoginDto) {
    return this.authService.login(loginDto);
  }

  @Post('apple')
  @Public()
  @Throttle({ default: { limit: 5, ttl: 60_000 } })
  @HttpCode(HttpStatus.OK)
  @ApiOperation({ summary: 'Sign in with Apple (identity token)' })
  @ApiResponse({ status: 200, description: 'Tokens issued' })
  @ApiResponse({ status: 401, description: 'Invalid token' })
  @ApiResponse({ status: 503, description: 'Server not configured for Apple' })
  async apple(@Body() dto: AppleAuthDto) {
    return this.authService.signInWithApple(dto);
  }

  @Post('google')
  @Public()
  @Throttle({ default: { limit: 5, ttl: 60_000 } })
  @HttpCode(HttpStatus.OK)
  @ApiOperation({ summary: 'Sign in with Google (ID token)' })
  @ApiResponse({ status: 200, description: 'Tokens issued' })
  @ApiResponse({ status: 401, description: 'Invalid token' })
  @ApiResponse({ status: 503, description: 'Server not configured for Google' })
  async google(@Body() dto: GoogleAuthDto) {
    return this.authService.signInWithGoogle(dto);
  }

  @Post('oauth/link/send-code')
  @Public()
  @Throttle({ default: { limit: 3, ttl: 60_000 } })
  @HttpCode(HttpStatus.OK)
  @ApiOperation({
    summary:
      'Send email OTP to confirm linking Google/Apple to an existing password account',
  })
  async oauthLinkSendCode(@Body() dto: OAuthLinkSendCodeDto) {
    return this.authService.sendOAuthLinkCode(dto);
  }

  @Post('oauth/complete-signup')
  @Public()
  @Throttle({ default: { limit: 5, ttl: 60_000 } })
  @HttpCode(HttpStatus.OK)
  @ApiOperation({
    summary: 'Create the Apple/Google account deferred by deferNewAccount (handle, name, avatar preset)',
  })
  @ApiResponse({ status: 200, description: 'Account created; tokens issued' })
  @ApiResponse({ status: 401, description: 'Invalid or expired signup token' })
  @ApiResponse({ status: 409, description: 'Username already taken' })
  async oauthCompleteSignup(@Body() dto: OAuthCompleteSignupDto) {
    return this.authService.completeOAuthSignup(dto);
  }

  @Post('oauth/link')
  @Public()
  @Throttle({ default: { limit: 5, ttl: 60_000 } })
  @HttpCode(HttpStatus.OK)
  @ApiOperation({
    summary:
      'Link Google/Apple to existing account after password or email OTP step-up',
  })
  @ApiResponse({ status: 200, description: 'Tokens issued after link' })
  @ApiResponse({ status: 401, description: 'Invalid step-up' })
  @ApiResponse({ status: 409, description: 'oauth_link_required / already linked' })
  async oauthLink(@Body() dto: OAuthLinkConfirmDto) {
    return this.authService.confirmOAuthLink(dto);
  }

  @Post('oauth/unlink')
  @UseGuards(JwtAuthGuard)
  @ApiBearerAuth()
  @Throttle({ default: { limit: 5, ttl: 60_000 } })
  @HttpCode(HttpStatus.OK)
  @ApiOperation({
    summary:
      'Unlink Google/Apple after password step-up (refuses if account has no password)',
  })
  @ApiResponse({ status: 200, description: 'Provider unlinked; session rotated' })
  @ApiResponse({ status: 400, description: 'Not linked / would lock out' })
  @ApiResponse({ status: 401, description: 'Invalid password' })
  async oauthUnlink(
    @Request() req: { user: { sub: string } },
    @Body() dto: OAuthUnlinkDto,
  ) {
    return this.authService.unlinkOAuthProvider(req.user.sub, dto);
  }

  @Post('refresh')
  @Public()
  @Throttle({ default: { limit: 30, ttl: 60_000 } })
  @HttpCode(HttpStatus.OK)
  @ApiOperation({ summary: 'Refresh access token' })
  @ApiResponse({ status: 200, description: 'Token successfully refreshed' })
  @ApiResponse({ status: 401, description: 'Invalid refresh token' })
  async refresh(@Body() refreshTokenDto: RefreshTokenDto) {
    return this.authService.refreshToken(refreshTokenDto.refreshToken);
  }

  @Post('logout')
  @Public()
  @Throttle({ default: { limit: 30, ttl: 60_000 } })
  @HttpCode(HttpStatus.OK)
  @ApiOperation({
    summary:
      'Revoke current refresh token (or all sessions) and denylist access JWT jti when provided (body or Bearer). Call before clearing local tokens.',
  })
  @ApiResponse({ status: 200, description: 'Refresh revoked (idempotent)' })
  async logout(
    @Body() dto: LogoutDto,
    @Headers('authorization') authorization?: string,
  ) {
    return this.authService.logout({
      ...dto,
      accessToken: accessTokenFromLogoutRequest(dto, authorization),
    });
  }

  @Get('me')
  @UseGuards(JwtAuthGuard)
  @ApiBearerAuth()
  @ApiOperation({ summary: 'Get current user profile' })
  @ApiResponse({ status: 200, description: 'Current user profile' })
  @ApiResponse({ status: 401, description: 'Unauthorized' })
  async getProfile(@Request() req) {
    return this.authService.validateUser(req.user.sub);
  }

  @Patch('me')
  @UseGuards(JwtAuthGuard)
  @ApiBearerAuth()
  @HttpCode(HttpStatus.OK)
  @ApiOperation({ summary: 'Update current user profile (partial)' })
  @ApiResponse({ status: 200, description: 'Updated profile' })
  @ApiResponse({
    status: 409,
    description:
      'Conflict (email/username taken, or savedGearProfiles / emergency / adminDashboardLayout stale — reload expected*Rev)',
  })
  async updateProfile(@Request() req, @Body() dto: UpdateProfileDto) {
    return this.authService.updateProfile(req.user.sub, dto);
  }

  @Post('email/confirm')
  @UseGuards(JwtAuthGuard)
  @ApiBearerAuth()
  @Throttle({ default: { limit: 5, ttl: 60_000 } })
  @HttpCode(HttpStatus.OK)
  @ApiOperation({
    summary:
      'Confirm pending email change with OTP sent to the new address; rotates session',
  })
  async confirmEmailChange(
    @Request() req,
    @Body() dto: ConfirmEmailChangeDto,
  ) {
    return this.authService.confirmEmailChange(req.user.sub, dto.code);
  }

  @Patch('password')
  @UseGuards(JwtAuthGuard)
  @ApiBearerAuth()
  @Throttle({ default: { limit: 5, ttl: 60_000 } })
  @HttpCode(HttpStatus.OK)
  @ApiOperation({ summary: 'Change password (e.g. after temporary partner password)' })
  async changePassword(@Request() req: any, @Body() dto: ChangePasswordDto) {
    return this.authService.changePassword(req.user.sub, dto);
  }

  @Post('forgot-password')
  @Public()
  @Throttle({ default: { limit: 3, ttl: 60_000 } })
  @HttpCode(HttpStatus.OK)
  @ApiOperation({ summary: 'Request password reset' })
  @ApiResponse({ status: 200, description: 'Password reset code sent (if user exists)' })
  async forgotPassword(@Body() forgotPasswordDto: ForgotPasswordDto) {
    return await this.authService.forgotPassword(forgotPasswordDto);
  }

  @Post('verify-reset-code')
  @Public()
  @Throttle({ default: { limit: 5, ttl: 60_000 } })
  @HttpCode(HttpStatus.OK)
  @ApiOperation({ summary: 'Verify password reset code' })
  @ApiResponse({ status: 200, description: 'Verification code is valid' })
  @ApiResponse({ status: 400, description: 'Invalid or expired code' })
  async verifyResetCode(@Body() verifyResetCodeDto: VerifyResetCodeDto) {
    return this.authService.verifyResetCode(verifyResetCodeDto);
  }

  @Post('reset-password')
  @Public()
  @Throttle({ default: { limit: 3, ttl: 60_000 } })
  @HttpCode(HttpStatus.OK)
  @ApiOperation({ summary: 'Reset password with verification code' })
  @ApiResponse({ status: 200, description: 'Password reset successfully' })
  @ApiResponse({ status: 400, description: 'Invalid or expired code' })
  async resetPassword(@Body() resetPasswordDto: ResetPasswordDto) {
    return this.authService.resetPassword(resetPasswordDto);
  }
}
