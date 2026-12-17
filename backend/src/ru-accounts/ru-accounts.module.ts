import { Module } from '@nestjs/common';
import { ConfigModule, ConfigService } from '@nestjs/config';
import { TypeOrmModule, getRepositoryToken } from '@nestjs/typeorm';
import { Repository } from 'typeorm';
import { User } from '../users/entities/user.entity';
import { RuAccountPiiRow } from './ru-account-pii.row';
import { RU_PII_REPO, RuAccountService } from './ru-account.service';
import { RuUserPiiSubscriber } from './ru-user.subscriber';

export function ruDbEnabled(): boolean {
  return Boolean(process.env.RU_DB_HOST?.trim());
}

@Module({
  imports: [
    ConfigModule,
    TypeOrmModule.forFeature([User]),
    ...(ruDbEnabled()
      ? [
          TypeOrmModule.forRootAsync({
            name: 'ru-accounts',
            imports: [ConfigModule],
            inject: [ConfigService],
            useFactory: (config: ConfigService) => ({
              type: 'postgres' as const,
              host: config.get<string>('RU_DB_HOST'),
              port: parseInt(config.get<string>('RU_DB_PORT', '5432'), 10),
              username: config.get<string>('RU_DB_USERNAME'),
              password: config.get<string>('RU_DB_PASSWORD'),
              database: config.get<string>('RU_DB_DATABASE', 'ru_accounts'),
              entities: [RuAccountPiiRow],
              synchronize: false,
              logging: false,
            }),
          }),
          TypeOrmModule.forFeature([RuAccountPiiRow], 'ru-accounts'),
        ]
      : []),
  ],
  providers: [
    RuAccountService,
    RuUserPiiSubscriber,
    {
      provide: RU_PII_REPO,
      useFactory: (repo?: Repository<RuAccountPiiRow>) => repo ?? null,
      inject: ruDbEnabled()
        ? [getRepositoryToken(RuAccountPiiRow, 'ru-accounts')]
        : [],
    },
  ],
  exports: [RuAccountService],
})
export class RuAccountsModule {}
