import {
  Body,
  Controller,
  Delete,
  Get,
  Headers,
  HttpCode,
  HttpStatus,
  Param,
  Patch,
  Post,
  Request,
  Query,
  UseGuards,
} from '@nestjs/common';
import {
  ApiBearerAuth,
  ApiOperation,
  ApiResponse,
  ApiTags,
} from '@nestjs/swagger';
import { Throttle } from '@nestjs/throttler';
import { JwtAuthGuard } from '../auth/guards/jwt-auth.guard';
import { UsersService } from './users.service';
import { UserProfileSummaryService } from './user-profile-summary.service';
import { PushService } from '../push/push.service';
import { RegisterPushTokenDto } from './dto/register-push-token.dto';
import { DeleteMyAccountDto } from './dto/delete-my-account.dto';
import { LocationService } from '../location/location.service';
import { UpdatePrivacySettingsDto } from '../location/dto/update-privacy-settings.dto';
import { UpdateNotificationSettingsDto } from '../location/dto/update-notification-settings.dto';
import { UpdateLocationSettingsDto } from '../location/dto/update-location-settings.dto';
import { ReportLocationDto } from '../location/dto/report-location.dto';

function extractForwardedIp(forwardedFor?: string): string | null {
  if (!forwardedFor) {
    return null;
  }
  const first = forwardedFor.split(',')[0]?.trim();
  return first && first.length > 0 ? first : null;
}

@ApiTags('users')
@Controller('users')
@UseGuards(JwtAuthGuard)
@ApiBearerAuth()
export class UsersController {
  constructor(
    private readonly usersService: UsersService,
    private readonly pushService: PushService,
    private readonly locationService: LocationService,
    private readonly profileSummaryService: UserProfileSummaryService,
  ) {}

  @Post('me/push-token')
  @HttpCode(HttpStatus.OK)
  @Throttle({ default: { limit: 20, ttl: 60_000 } })
  @ApiOperation({
    summary:
      'Register device token for push. Cross-user reclaim of a recently-active token requires confirmReplace=true (fail-closed).',
  })
  @ApiResponse({ status: 409, description: 'push_token_in_use — confirmReplace required' })
  @ApiResponse({ status: 429, description: 'push_token_reclaim_rate_limited' })
  async registerPushToken(
    @Request() req: { user: { sub: string } },
    @Body() dto: RegisterPushTokenDto,
  ) {
    await this.pushService.registerToken(
      req.user.sub,
      dto.token,
      dto.platform ?? 'ios',
      { confirmReplace: dto.confirmReplace === true },
    );
    return { ok: true };
  }

  @Patch('me/settings/privacy')
  @HttpCode(HttpStatus.OK)
  @ApiOperation({
    summary:
      'Update privacy columns + optional diverProfile.privacy field-visibility (optimistic rev)',
  })
  updatePrivacy(
    @Request() req: { user: { sub: string } },
    @Body() dto: UpdatePrivacySettingsDto,
  ) {
    return this.locationService.updatePrivacySettings(req.user.sub, dto);
  }

  @Patch('me/settings/notifications')
  @HttpCode(HttpStatus.OK)
  @ApiOperation({
    summary:
      'Update notification prefs (persisted in diverProfile; optimistic rev)',
  })
  updateNotifications(
    @Request() req: { user: { sub: string } },
    @Body() dto: UpdateNotificationSettingsDto,
  ) {
    return this.locationService.updateNotificationSettings(req.user.sub, dto);
  }

  @Patch('me/location-settings')
  @HttpCode(HttpStatus.OK)
  @ApiOperation({
    summary:
      'Update discover opt-in; shareLocation requires expectedPrivacySettingsRev (prefer /settings/privacy)',
  })
  updateLocationSettings(
    @Request() req: { user: { sub: string } },
    @Body() dto: UpdateLocationSettingsDto,
  ) {
    return this.locationService.updateLocationSettings(req.user.sub, dto);
  }

  @Post('me/location')
  @HttpCode(HttpStatus.OK)
  @ApiOperation({ summary: 'Report current or last-known location' })
  reportLocation(
    @Request() req: { user: { sub: string } },
    @Body() dto: ReportLocationDto,
  ) {
    return this.locationService.reportLocation(req.user.sub, dto);
  }

  @Get('discover/nearby')
  @ApiOperation({ summary: 'Discover divers nearby (opt-in, blurred coords)' })
  discoverNearby(
    @Request() req: { user: { sub: string } },
    @Query('lat') lat?: string,
    @Query('lng') lng?: string,
    @Query('radiusKm') radiusKm?: string,
    @Query('fromLat') fromLat?: string,
    @Query('fromLng') fromLng?: string,
  ) {
    const parsedFromLat = fromLat != null ? parseFloat(fromLat) : undefined;
    const parsedFromLng = fromLng != null ? parseFloat(fromLng) : undefined;
    return this.locationService.discoverNearby(
      req.user.sub,
      parseFloat(lat ?? 'NaN'),
      parseFloat(lng ?? 'NaN'),
      radiusKm ? parseFloat(radiusKm) : 100,
      parsedFromLat,
      parsedFromLng,
    );
  }

  @Get('search')
  @ApiOperation({ summary: 'Search users by email or name (min 2 chars)' })
  @ApiResponse({ status: 200, description: 'Matching users (max 50)' })
  async search(
    @Request() req: { user: { sub: string } },
    @Query('query') query?: string,
  ) {
    return this.usersService.search(req.user.sub, query ?? '');
  }

  @Get('me/export')
  @Throttle({ default: { limit: 3, ttl: 60_000 } })
  @ApiOperation({ summary: 'Export my personal data (GDPR/DSAR)' })
  @ApiResponse({ status: 200, description: 'Personal data export payload' })
  exportMe(
    @Request() req: { user: { sub: string } },
    @Headers('user-agent') userAgent?: string,
    @Headers('x-correlation-id') correlationId?: string,
    @Headers('x-forwarded-for') forwardedFor?: string,
  ) {
    return this.usersService.exportMyData(req.user.sub, {
      userAgent: userAgent ?? null,
      correlationId: correlationId ?? null,
      ip: extractForwardedIp(forwardedFor),
    });
  }

  @Post('me/delete/send-code')
  @Throttle({ default: { limit: 3, ttl: 60_000 } })
  @HttpCode(HttpStatus.OK)
  @ApiOperation({
    summary:
      'Send email OTP required to delete account when password re-auth is unavailable',
  })
  sendDeleteCode(@Request() req: { user: { sub: string } }) {
    return this.usersService.sendAccountDeleteCode(req.user.sub);
  }

  @Delete('me')
  @Throttle({ default: { limit: 2, ttl: 60_000 } })
  @HttpCode(HttpStatus.OK)
  @ApiOperation({
    summary:
      'Delete (anonymize) my account — requires currentPassword or emailCode (not session age alone)',
  })
  @ApiResponse({ status: 200, description: 'Account deletion scheduled/completed' })
  @ApiResponse({ status: 400, description: 'Missing explicit delete confirmation' })
  @ApiResponse({ status: 401, description: 'Missing/invalid password or email OTP' })
  deleteMe(
    @Request() req: { user: { sub: string } },
    @Body() dto: DeleteMyAccountDto,
    @Headers('x-account-delete-confirm') deleteConfirmHeader?: string,
    @Headers('user-agent') userAgent?: string,
    @Headers('x-correlation-id') correlationId?: string,
    @Headers('x-forwarded-for') forwardedFor?: string,
  ) {
    return this.usersService.deleteMyAccount(req.user.sub, dto, {
      deleteConfirmHeader: deleteConfirmHeader ?? null,
      userAgent: userAgent ?? null,
      correlationId: correlationId ?? null,
      ip: extractForwardedIp(forwardedFor),
    });
  }

  @Post('me/abort-incomplete-signup')
  @Throttle({ default: { limit: 5, ttl: 60_000 } })
  @HttpCode(HttpStatus.OK)
  @ApiOperation({
    summary:
      'Abort incomplete profile onboarding: delete fresh empty account, else client should sign out only',
  })
  @ApiResponse({ status: 200, description: '{ ok, deleted }' })
  abortIncompleteSignup(
    @Request() req: { user: { sub: string } },
    @Headers('user-agent') userAgent?: string,
    @Headers('x-correlation-id') correlationId?: string,
    @Headers('x-forwarded-for') forwardedFor?: string,
  ) {
    return this.usersService.abortIncompleteSignup(req.user.sub, {
      userAgent: userAgent ?? null,
      correlationId: correlationId ?? null,
      ip: extractForwardedIp(forwardedFor),
    });
  }

  @Get(':id/summary')
  @ApiOperation({ summary: 'Friend-aware profile summary (dives, countries, cert)' })
  async getSummary(
    @Request() req: { user: { sub: string } },
    @Param('id') id: string,
  ) {
    return this.profileSummaryService.getSummary(id, req.user.sub);
  }

  @Get(':id')
  @ApiOperation({
    summary:
      'Get public user profile by id (privacy-aware: private non-friends get a minimal stub)',
  })
  @ApiResponse({ status: 404, description: 'User not found' })
  async getById(
    @Request() req: { user: { sub: string } },
    @Param('id') id: string,
  ) {
    return this.usersService.findById(id, req.user.sub);
  }
}
