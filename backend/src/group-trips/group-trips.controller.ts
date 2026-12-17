import {
  Body,
  Controller,
  Delete,
  Get,
  HttpCode,
  HttpStatus,
  Param,
  Post,
  Request,
  UseGuards,
} from '@nestjs/common';
import {
  ApiBearerAuth,
  ApiOperation,
  ApiTags,
} from '@nestjs/swagger';
import { JwtAuthGuard } from '../auth/guards/jwt-auth.guard';
import { GroupTripsService } from './group-trips.service';
import { CreateGroupTripDto } from './dto/create-group-trip.dto';
import { AddTripMemberDto } from './dto/add-trip-member.dto';
import { AddGroupTripItineraryDto } from './dto/add-itinerary-item.dto';

@ApiTags('group-trips')
@Controller('group-trips')
@UseGuards(JwtAuthGuard)
@ApiBearerAuth()
export class GroupTripsController {
  constructor(private readonly groupTripsService: GroupTripsService) {}

  @Get()
  @ApiOperation({ summary: 'List my group trips' })
  list(@Request() req: { user: { sub: string } }) {
    return this.groupTripsService.listForUser(req.user.sub);
  }

  @Get(':id')
  @ApiOperation({ summary: 'Get group trip details' })
  getOne(
    @Request() req: { user: { sub: string } },
    @Param('id') id: string,
  ) {
    return this.groupTripsService.getById(id, req.user.sub);
  }

  @Post()
  @HttpCode(HttpStatus.CREATED)
  @ApiOperation({ summary: 'Create group trip and linked group chat' })
  create(
    @Request() req: { user: { sub: string } },
    @Body() dto: CreateGroupTripDto,
  ) {
    return this.groupTripsService.create(req.user.sub, dto);
  }

  @Post(':id/members')
  @HttpCode(HttpStatus.OK)
  @ApiOperation({
    summary:
      'Invite a friend (pending until they accept — does not add to chat)',
  })
  addMember(
    @Request() req: { user: { sub: string } },
    @Param('id') id: string,
    @Body() dto: AddTripMemberDto,
  ) {
    return this.groupTripsService.addMember(id, req.user.sub, dto.userId);
  }

  @Post(':id/invites/accept')
  @HttpCode(HttpStatus.OK)
  @ApiOperation({ summary: 'Accept a group trip invite (joins trip chat)' })
  acceptInvite(
    @Request() req: { user: { sub: string } },
    @Param('id') id: string,
  ) {
    return this.groupTripsService.acceptInvite(id, req.user.sub);
  }

  @Post(':id/invites/decline')
  @HttpCode(HttpStatus.OK)
  @ApiOperation({ summary: 'Decline a group trip invite' })
  declineInvite(
    @Request() req: { user: { sub: string } },
    @Param('id') id: string,
  ) {
    return this.groupTripsService.declineInvite(id, req.user.sub);
  }

  @Post(':id/leave')
  @HttpCode(HttpStatus.OK)
  @ApiOperation({
    summary:
      'Leave a group trip (accepted members; removes from trip chat). Organizer cannot leave.',
  })
  leave(
    @Request() req: { user: { sub: string } },
    @Param('id') id: string,
  ) {
    return this.groupTripsService.leave(id, req.user.sub);
  }

  @Delete(':id/members/:userId')
  @HttpCode(HttpStatus.OK)
  @ApiOperation({
    summary:
      'Organizer removes a member or cancels a pending invite (drops chat access)',
  })
  removeMember(
    @Request() req: { user: { sub: string } },
    @Param('id') id: string,
    @Param('userId') userId: string,
  ) {
    return this.groupTripsService.removeMember(id, req.user.sub, userId);
  }

  @Post(':id/itinerary')
  @HttpCode(HttpStatus.OK)
  @ApiOperation({
    summary: 'Append dive site/center (or activity) to trip itinerary',
  })
  addItinerary(
    @Request() req: { user: { sub: string } },
    @Param('id') id: string,
    @Body() dto: AddGroupTripItineraryDto,
  ) {
    return this.groupTripsService.addItineraryItem(id, req.user.sub, dto);
  }
}
