import { Body, Controller, Get, Put, Request, UseGuards } from '@nestjs/common';
import { ApiBearerAuth, ApiOperation, ApiTags } from '@nestjs/swagger';
import { JwtAuthGuard } from '../auth/guards/jwt-auth.guard';
import { AchievementsService } from './achievements.service';
import { SyncAchievementsDto } from './dto/sync-achievements.dto';

@ApiTags('achievements')
@Controller('users/me/achievements')
@UseGuards(JwtAuthGuard)
@ApiBearerAuth()
export class AchievementsController {
  constructor(private readonly achievementsService: AchievementsService) {}

  @Get()
  @ApiOperation({ summary: 'List synced achievement unlocks for current user' })
  list(@Request() req: { user: { sub: string } }) {
    return this.achievementsService.listForUser(req.user.sub);
  }

  @Put()
  @ApiOperation({
    summary:
      'Upsert achievement unlocks (client-computed); earliest unlockedAt wins',
  })
  sync(
    @Request() req: { user: { sub: string } },
    @Body() dto: SyncAchievementsDto,
  ) {
    return this.achievementsService.syncForUser(req.user.sub, dto);
  }
}
