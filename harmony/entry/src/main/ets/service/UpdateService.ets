export interface UpdateManifest {
  version: string;
  notes: string;
  downloadUrl: string;
  sha256: string;
}

export class UpdateService {
  static isNewer(current: string, candidate: string): boolean {
    const left = current.split('.').map((value: string) => Number(value) || 0);
    const right = candidate.split('.').map((value: string) => Number(value) || 0);
    const length = Math.max(left.length, right.length);
    for (let i = 0; i < length; i += 1) {
      const a = left[i] || 0;
      const b = right[i] || 0;
      if (b !== a) {
        return b > a;
      }
    }
    return false;
  }

  static validate(manifest: UpdateManifest): boolean {
    return manifest.version.trim().length > 0 &&
      manifest.downloadUrl.startsWith('https://') &&
      /^[0-9a-fA-F]{64}$/.test(manifest.sha256);
  }
}