import {
  Controller,
  Get,
  Param,
  Query,
  Req,
  UseGuards,
} from '@nestjs/common';
import { ApiBearerAuth, ApiOperation, ApiTags } from '@nestjs/swagger';
import { JwtAuthGuard } from '../auth/guards/jwt-auth.guard';
import { PermissionsGuard } from '../auth/rbac/permissions.guard';
import { RequirePermissions } from '../auth/rbac/permissions.decorator';
import { Permission } from '../auth/rbac/permissions';
import { ChatService } from '../chat/chat.service';

@ApiTags('admin-support')
@Controller('admin/support/chats')
@UseGuards(JwtAuthGuard, PermissionsGuard)
@ApiBearerAuth()
export class AdminSupportChatsController {
  constructor(private readonly chatService: ChatService) {}

  @Get()
  @ApiOperation({
    summary: 'List in-app support chats (APP_SUPPORT_TOPIC) for admin inbox',
  })
  @RequirePermissions(Permission.MANAGE_SUPPORT)
  async list(@Query('limit') limit?: string) {
    const n = limit ? Number(limit) : 80;
    const items = await this.chatService.listAppSupportInboxForAdmin(
      Number.isFinite(n) ? n : 80,
    );
    return { success: true, items };
  }

  @Get(':conversationId')
  @ApiOperation({
    summary: 'Open a support chat as panel admin (join thread + deep link)',
  })
  @RequirePermissions(Permission.MANAGE_SUPPORT)
  async open(
    @Param('conversationId') conversationId: string,
    @Req() req: { user?: { sub?: string } },
  ) {
    const adminId = req.user?.sub;
    if (!adminId) {
      return { success: false, message: 'Unauthorized' };
    }
    const data = await this.chatService.openAppSupportConversationForAdmin(
      conversationId,
      adminId,
    );
    return { success: true, data };
  }
}
