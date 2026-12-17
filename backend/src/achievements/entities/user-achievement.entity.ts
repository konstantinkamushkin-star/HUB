import { Column, Entity, Index, PrimaryColumn, UpdateDateColumn } from 'typeorm';

@Entity('user_achievements')
@Index(['userId'])
export class UserAchievementEntity {
  @PrimaryColumn({ type: 'uuid', name: 'user_id' })
  userId: string;

  @PrimaryColumn({ type: 'text', name: 'achievement_id' })
  achievementId: string;

  @Column({ type: 'timestamptz', name: 'unlocked_at' })
  unlockedAt: Date;

  @UpdateDateColumn({ type: 'timestamptz', name: 'updated_at' })
  updatedAt: Date;
}
