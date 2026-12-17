import { filterPublicMediaUrls, normalizeStoredMediaUrl } from './media-url.util';

describe('filterPublicMediaUrls', () => {
  const pub =
    'https://cdn.example/api/media/files/aaaaaaaa-bbbb-4ccc-8ddd-eeeeeeeeeeee.jpg?exp=1&sig=x';
  const priv =
    '/api/media/private/aaaaaaaa-bbbb-4ccc-8ddd-eeeeeeeeeeee.jpg?exp=1&sig=y';

  it('keeps only public media canonical paths', () => {
    expect(filterPublicMediaUrls([pub, priv, 'not-a-url'])).toEqual([
      '/api/media/files/aaaaaaaa-bbbb-4ccc-8ddd-eeeeeeeeeeee.jpg',
    ]);
  });

  it('dedupes by filename', () => {
    expect(filterPublicMediaUrls([pub, normalizeStoredMediaUrl(pub)])).toEqual([
      '/api/media/files/aaaaaaaa-bbbb-4ccc-8ddd-eeeeeeeeeeee.jpg',
    ]);
  });
});
