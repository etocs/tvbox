import http from '@ohos.net.http';

export class HttpService {
  async getText(url: string, timeoutMs: number = 10000): Promise<string> {
    if (!url.startsWith('https://')) {
      throw new Error('仅允许 HTTPS 源');
    }
    const client = http.createHttp();
    try {
      const response = await client.request(url, {
        method: http.RequestMethod.GET,
        connectTimeout: timeoutMs,
        readTimeout: timeoutMs,
        expectDataType: http.HttpDataType.STRING
      });
      if (response.responseCode < 200 || response.responseCode >= 300) {
        throw new Error('源请求失败: ' + response.responseCode.toString());
      }
      return response.result as string;
    } finally {
      client.destroy();
    }
  }
}