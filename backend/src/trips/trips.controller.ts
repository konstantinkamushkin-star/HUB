import {
  BadRequestException,
  Body,
  Controller,
  Delete,
  Get,
  HttpCode,
  HttpStatus,
  Param,
  Patch,
  Post,
  Put,
  Query,
  Req,
  Request,
  UseGuards,
} from '@nestjs/common';
import {
  ApiBearerAuth,
  ApiOperation,
  ApiResponse,
  ApiTags,
} from '@nestjs/swagger';
import { JwtAuthGuard } from '../auth/guards/jwt-auth.guard';
import { OptionalJwtAuthGuard } from '../auth/guards/optional-jwt-auth.guard';
import { TripImportService } from '../trip-import/trip-import.service';
import { ImportTripUrlDto } from './dto/import-trip-url.dto';
import { CreateTripDto } from './dto/create-trip.dto';
import { UpdateTripDto } from './dto/update-trip.dto';
import { TripsService } from './trips.service';
import { TripsWriteService } from './trips-write.service';
import { BookTripDto } from './dto/book-trip.dto';
import { BuddySearchService } from '../buddy-search/buddy-search.service';
import { UpsertBuddySearchDto } from '../buddy-search/dto/upsert-buddy-search.dto';

@ApiTags('trips')
@Controller('trips')
export class TripsController {
  constructor(
    private readonly tripsService: TripsService,
    private readonly tripImportService: TripImportService,
    private readonly tripsWrite: TripsWriteService,
    private readonly buddySearch: BuddySearchService,
  ) {}

  @Post()
  @UseGuards(JwtAuthGuard)
  @ApiBearerAuth()
  @HttpCode(HttpStatus.CREATED)
  @ApiOperation({
    summary: 'Create trip for a dive center you manage (mobile / partner)',
  })
  async createTrip(
    @Request() req: { user: { sub: string; role?: string } },
    @Body() dto: CreateTripDto,
  ) {
    if (dto.endDate < dto.startDate) {
      throw new BadRequestException('endDate must be on or after startDate');
    }
    const diveCenterId = dto.diveCenterId?.trim() || '';
    const tripPayload = {
      tripType: dto.tripType,
      name: dto.name.trim(),
      hotelId: dto.tripType === 'daily' ? dto.hotelId ?? null : null,
      yachtId: dto.tripType === 'safari' ? dto.yachtId ?? null : null,
      hotelLabel: dto.tripType === 'daily' ? dto.hotelLabel?.trim() || null : null,
      yachtLabel: dto.tripType === 'safari' ? dto.yachtLabel?.trim() || null : null,
      country: dto.country.trim(),
      region: dto.region.trim(),
      startDate: dto.startDate,
      endDate: dto.endDate,
      minimumCertificationLevel: dto.minimumCertificationLevel?.trim() || null,
      minimumDives: dto.minimumDives ?? null,
      description: (dto.description ?? '').trim(),
      photoUrls: dto.photoUrls?.length ? dto.photoUrls : [],
      totalSpots: dto.totalSpots ?? 10,
      nitroxAvailable: dto.nitroxAvailable ?? false,
      equipmentRentalAvailable: dto.equipmentRentalAvailable ?? false,
      groupLeaderId: dto.groupLeaderId ?? null,
      programDays: dto.programDays ?? [],
      additionalExpenses: dto.additionalExpenses ?? [],
      priceDetails:
        dto.priceDetails && typeof dto.priceDetails === 'object'
          ? dto.priceDetails
          : { currency: 'USD' },
      availableCourseIds: dto.availableCourseIds?.length
        ? dto.availableCourseIds
        : [],
    };

    if (diveCenterId) {
      await this.tripsWrite.assertUserCanImportTripsForDiveCenter(
        diveCenterId,
        req.user.sub,
        req.user.role,
      );
      return this.tripsWrite.createTrip({
        organizerId: diveCenterId,
        organizerType: 'dive_center',
        ...tripPayload,
      });
    }

    await this.tripsWrite.assertUserCanCreateUserTrip(
      req.user.sub,
      req.user.role,
    );
    return this.tripsWrite.createTrip({
      organizerId: req.user.sub,
      organizerType: 'user',
      ...tripPayload,
      groupLeaderId: null,
      availableCourseIds: [],
    });
  }

  @Get()
  @HttpCode(HttpStatus.OK)
  async getTrips(
    @Query('tripType') tripType?: string,
    @Query('country') country?: string,
    @Query('startDate') startDate?: string,
    @Query('endDate') endDate?: string,
    @Query('minCertificationLevel') minCertificationLevel?: string,
    @Query('nitroxAvailable') nitroxAvailable?: string,
    @Query('equipmentRentalAvailable') equipmentRentalAvailable?: string,
    @Query('availableSpots') availableSpots?: string,
    @Query('organizerId') organizerId?: string,
  ) {
    try {
      const trips = await this.tripsService.getTrips({
        tripType,
        country,
        startDate,
        endDate,
        minCertificationLevel,
        nitroxAvailable: nitroxAvailable === 'true',
        equipmentRentalAvailable: equipmentRentalAvailable === 'true',
        availableSpots: availableSpots === 'true',
        organizerId: organizerId?.trim() || undefined,
      });
      return trips;
    } catch (error) {
      console.error('Error in getTrips endpoint:', error);
      throw error;
    }
  }

  @Get('mine')
  @UseGuards(JwtAuthGuard)
  @ApiBearerAuth()
  @HttpCode(HttpStatus.OK)
  @ApiOperation({ summary: 'Trips booked by the current user' })
  async getMyBookedTrips(@Request() req: { user: { sub: string } }) {
    return this.tripsService.getTripsBookedByUser(req.user.sub);
  }

  @Patch(':id')
  @UseGuards(JwtAuthGuard)
  @ApiBearerAuth()
  @HttpCode(HttpStatus.OK)
  @ApiOperation({ summary: 'Update trip (organizer / dive center you manage)' })
  async updateTrip(
    @Request() req: { user: { sub: string; role?: string } },
    @Param('id') id: string,
    @Body() dto: UpdateTripDto,
  ) {
    if (dto.endDate < dto.startDate) {
      throw new BadRequestException('endDate must be on or after startDate');
    }
    return this.tripsWrite.updateTripById(id, dto, req.user.sub, req.user.role);
  }

  @Delete(':id')
  @UseGuards(JwtAuthGuard)
  @ApiBearerAuth()
  @HttpCode(HttpStatus.NO_CONTENT)
  @ApiOperation({ summary: 'Delete trip with no bookings (organizer / managed center)' })
  async deleteTrip(
    @Request() req: { user: { sub: string; role?: string } },
    @Param('id') id: string,
  ) {
    await this.tripsWrite.deleteTripById(id, req.user.sub, req.user.role);
  }

  @Get(':id/chat')
  @UseGuards(JwtAuthGuard)
  @ApiBearerAuth()
  @HttpCode(HttpStatus.OK)
  @ApiOperation({ summary: 'Get trip group chat conversation id (organizer or participant)' })
  @ApiResponse({ status: 200, description: '{ conversationId }' })
  @ApiResponse({ status: 403, description: 'No access' })
  @ApiResponse({ status: 404, description: 'Trip or chat not found' })
  async getTripChat(
    @Request() req: { user: { sub: string } },
    @Param('id') id: string,
  ) {
    return this.tripsService.getTripChat(req.user.sub, id);
  }

  @Get(':id/buddies')
  @UseGuards(JwtAuthGuard)
  @ApiBearerAuth()
  @HttpCode(HttpStatus.OK)
  @ApiOperation({
    summary:
      'Alias of GET /buddy-search (questionnaires are not tied to a trip)',
  })
  async listTripBuddies(@Request() req: { user: { sub: string } }) {
    return this.buddySearch.list(req.user.sub);
  }

  @Put(':id/buddy')
  @UseGuards(JwtAuthGuard)
  @ApiBearerAuth()
  @HttpCode(HttpStatus.OK)
  @ApiOperation({
    summary:
      'Alias of PUT /buddy-search (questionnaires are not tied to a trip)',
  })
  async upsertTripBuddy(
    @Request() req: { user: { sub: string } },
    @Body() dto: UpsertBuddySearchDto,
  ) {
    return this.buddySearch.upsert(req.user.sub, dto);
  }

  @Delete(':id/buddy')
  @UseGuards(JwtAuthGuard)
  @ApiBearerAuth()
  @HttpCode(HttpStatus.OK)
  @ApiOperation({
    summary:
      'Alias of DELETE /buddy-search (questionnaires are not tied to a trip)',
  })
  async deleteTripBuddy(@Request() req: { user: { sub: string } }) {
    return this.buddySearch.remove(req.user.sub);
  }

  @Get(':id')
  @UseGuards(OptionalJwtAuthGuard)
  @ApiBearerAuth()
  @HttpCode(HttpStatus.OK)
  @ApiOperation({
    summary:
      'Trip detail — anonymous roster has no identities; JWT keeps viewer seat for isParticipant',
  })
  async getTrip(
    @Param('id') id: string,
    @Request() req: { user?: { sub?: string } },
  ) {
    try {
      const trip = await this.tripsService.getTrip(id, req.user?.sub);
      return trip;
    } catch (error) {
      console.error('Error in getTrip endpoint:', error);
      throw error;
    }
  }

  @Post(':id/join')
  @UseGuards(JwtAuthGuard)
  @ApiBearerAuth()
  @HttpCode(HttpStatus.OK)
  @ApiOperation({ summary: 'Join trip as diver (one spot, MVP; no payment)' })
  @ApiResponse({ status: 200, description: 'Joined' })
  @ApiResponse({ status: 409, description: 'Already joined or could not claim spot' })
  async joinTrip(
    @Request() req: { user: { sub: string } },
    @Param('id') id: string,
  ) {
    return this.tripsService.joinTrip(req.user.sub, id);
  }

  @Post(':id/book')
  @UseGuards(JwtAuthGuard)
  @ApiBearerAuth()
  @HttpCode(HttpStatus.OK)
  @ApiOperation({
    summary: 'Book trip with participant details (iOS TripBookingView)',
  })
  @ApiResponse({ status: 200, description: 'Booked trip' })
  @ApiResponse({ status: 409, description: 'Already booked or could not claim spots' })
  async bookTrip(
    @Request() req: { user: { sub: string } },
    @Param('id') id: string,
    @Body() dto: BookTripDto,
  ) {
    return this.tripsService.bookTrip(req.user.sub, id, dto.participants, {
      payment: dto.payment,
      notes: dto.notes,
      requestedCourses: dto.requestedCourses,
      clientRequestId: dto.clientRequestId,
      priceOptionId: dto.priceOptionId,
      gearRental: dto.gearRental,
    });
  }

  @Post('import/url')
  @UseGuards(JwtAuthGuard)
  @HttpCode(HttpStatus.OK)
  async importTripFromUrl(@Req() req: any, @Body() dto: ImportTripUrlDto) {
    return this.tripImportService.importTripFromUrlForOwner({
      url: dto.url,
      diveCenterId: dto.diveCenterId,
      userId: req.user?.sub,
      userRole: req.user?.role,
    });
  }
}
