export interface VideoItem {
  id: string;
  title: string;
  category: string;
  playUrl: string;
}

export class CatalogRepository {
  private items: Array<VideoItem> = [
    { id: 'demo-1', title: '示例影片', category: '推荐', playUrl: 'https://example.com/video.m3u8' },
    { id: 'demo-2', title: '新闻频道', category: '直播', playUrl: 'https://example.com/live.m3u8' }
  ];

  list(keyword: string = ''): Array<VideoItem> {
    const normalized = keyword.trim();
    if (normalized.length === 0) {
      return this.items.slice();
    }
    return this.items.filter((item: VideoItem) => item.title.includes(normalized) || item.category.includes(normalized));
  }
}