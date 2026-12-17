import {
  ArrayMaxSize,
  IsArray,
  IsString,
  MaxLength,
  MinLength,
} from 'class-validator';

/** Cap single-string translate cost / abuse. */
export const TRANSLATE_TEXT_MAX_CHARS = 4_000;
/** Cap batch size (each string still ≤ TRANSLATE_TEXT_MAX_CHARS). */
export const TRANSLATE_BATCH_MAX_ITEMS = 40;

export class TranslateRequestDto {
  @IsString()
  @MinLength(1)
  @MaxLength(TRANSLATE_TEXT_MAX_CHARS)
  text!: string;

  @IsString()
  @MaxLength(32)
  sourceLanguage!: string;

  @IsString()
  @MaxLength(32)
  targetLanguage!: string;
}

export class TranslateBatchRequestDto {
  @IsArray()
  @ArrayMaxSize(TRANSLATE_BATCH_MAX_ITEMS)
  @IsString({ each: true })
  @MaxLength(TRANSLATE_TEXT_MAX_CHARS, { each: true })
  texts!: string[];

  @IsString()
  @MaxLength(32)
  sourceLanguage!: string;

  @IsString()
  @MaxLength(32)
  targetLanguage!: string;
}
