import { Type } from 'class-transformer';
import {
  ArrayMaxSize,
  IsArray,
  IsDateString,
  IsString,
  MaxLength,
  ValidateNested,
} from 'class-validator';

export class AchievementUnlockItemDto {
  @IsString()
  @MaxLength(128)
  id: string;

  @IsDateString()
  unlockedAt: string;
}

export class SyncAchievementsDto {
  @IsArray()
  @ArrayMaxSize(200)
  @ValidateNested({ each: true })
  @Type(() => AchievementUnlockItemDto)
  items: AchievementUnlockItemDto[];
}
