export interface PlaybackRequest {
  title: string;
  uri: string;
}

export interface PlaybackState {
  prepared: boolean;
  title: string;
  uri: string;
  error: string;
}

/** Player boundary for the native migration. */
export class PlaybackService {
  private current: PlaybackState = {
    prepared: false,
    title: '',
    uri: '',
    error: ''
  };

  prepare(request: PlaybackRequest): PlaybackState {
    const uri = request.uri.trim();
    if (uri.length === 0) {
      this.current = { prepared: false, title: request.title, uri: '', error: '播放地址为空' };
      return this.current;
    }
    this.current = { prepared: true, title: request.title, uri, error: '' };
    return this.current;
  }

  state(): PlaybackState {
    return this.current;
  }

  stop(): void {
    this.current = { prepared: false, title: '', uri: '', error: '' };
  }
}