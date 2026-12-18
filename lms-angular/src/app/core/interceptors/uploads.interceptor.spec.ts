import { absoluteUploads } from './uploads.interceptor';

describe('absoluteUploads', () => {
  it('gives uploaded files the full site address, deep inside answers', () => {
    expect(absoluteUploads({
      a: '/uploads/p.png', b: ['/uploads/x.pdf', 'plain', 3], c: { d: '/api/x', e: null },
    })).toEqual({
      a: 'https://duare-shariye.fly.dev/uploads/p.png', b: ['https://duare-shariye.fly.dev/uploads/x.pdf', 'plain', 3], c: { d: '/api/x', e: null },
    });
  });
});
