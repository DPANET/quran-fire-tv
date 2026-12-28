#!/usr/bin/env python3
"""Uploads a new version of the app to the Amazon Appstore.

  python3 upload.py quran-tv.apk --notes "What changed"            leaves a draft to look at
  python3 upload.py quran-tv.apk --notes "What changed" --submit   also sends it to Amazon's review
  python3 upload.py quran-tv.apk --notes "What changed" --texts    also replaces the store texts

It only works for an app that is already in the store: Amazon wants the first version by hand.
It reads AMAZON_APP_ID, AMAZON_CLIENT_ID and AMAZON_CLIENT_SECRET from the environment, and never
prints them. The Developer Console has them under "Additional information" and "API Access".
"""
import argparse
import json
import os
import pathlib
import sys
import urllib.error
import urllib.parse
import urllib.request

LANGUAGE = 'en_US'
TEXTS = pathlib.Path(__file__).parent / 'listing' / LANGUAGE
APK_TYPE = 'application/vnd.android.package-archive'


class AmazonError(Exception):
    pass


class Amazon:
    def __init__(self, app_id, client_id, client_secret,
                 login='https://api.amazon.com', store='https://developer.amazon.com'):
        self.base = f'{store}/api/appstore/v1/applications/{app_id}/edits'
        form = urllib.parse.urlencode({
            'grant_type': 'client_credentials',
            'client_id': client_id,
            'client_secret': client_secret,
            'scope': 'appstore::apps:readwrite',
        }).encode()
        self.headers = {}
        answer, _ = self._send('POST', f'{login}/auth/o2/token', form, 'application/x-www-form-urlencoded')
        self.headers = {'Authorization': f'Bearer {answer["access_token"]}'}

    def _send(self, method, url, body=None, content_type=None, etag=None):
        headers = dict(self.headers)
        if content_type:
            headers['Content-Type'] = content_type
        if etag:
            headers['If-Match'] = etag
        if body is None and method == 'POST':
            body = b''
        request = urllib.request.Request(url, body, headers, method=method)
        try:
            with urllib.request.urlopen(request, timeout=600) as response:
                data = response.read()
                return (json.loads(data) if data.strip() else {}), response.headers.get('ETag')
        except urllib.error.HTTPError as error:
            reason = error.read().decode(errors='replace')[:500]
            if error.code == 412:
                reason += '\nThe app may be in review. Look at its status in the Developer Console.'
            raise AmazonError(f'{method} {urllib.parse.urlparse(url).path}: {error.code} {reason}') from None
        except urllib.error.URLError as error:
            raise AmazonError(f"Couldn't reach {urllib.parse.urlparse(url).netloc}: {error.reason}") from None

    def draft(self):
        """The id of the draft that is open, or of a new one. The app can only have one."""
        draft, _ = self._send('GET', self.base)
        if draft and draft.get('id'):
            print('Using the draft that is already open. It may hold other changes.')
            return draft['id']
        draft, _ = self._send('POST', self.base)
        return draft['id']

    def put_apk(self, draft, apk):
        """Replaces the app's file, which keeps the devices that were chosen for it."""
        files, _ = self._send('GET', f'{self.base}/{draft}/apks')
        if len(files) > 1:
            raise AmazonError('The store has more than one APK. Replace them in the Developer Console.')
        data = pathlib.Path(apk).read_bytes()
        if not files:
            return self._send('POST', f'{self.base}/{draft}/apks/upload', data, APK_TYPE)[0]
        url = f'{self.base}/{draft}/apks/{files[0]["id"]}'
        _, etag = self._send('GET', url)
        return self._send('PUT', f'{url}/replace', data, APK_TYPE, etag)[0]

    def put_listing(self, draft, changes):
        url = f'{self.base}/{draft}/listings/{LANGUAGE}'
        listing, etag = self._send('GET', url)
        unknown = changes.keys() - listing.keys()
        if unknown:
            raise AmazonError(f'The store listing has no {", ".join(sorted(unknown))}')
        self._send('PUT', url, json.dumps({**listing, **changes}).encode(), 'application/json', etag)

    def submit(self, draft):
        _, etag = self._send('GET', f'{self.base}/{draft}')
        self._send('POST', f'{self.base}/{draft}/commit', etag=etag)


def read_texts():
    def read(name):
        return (TEXTS / name).read_text(encoding='utf-8').strip()

    return {
        'title': read('title.txt'),
        'shortDescription': read('short_description.txt'),
        'fullDescription': read('full_description.txt'),
        'featureBullets': read('feature_bullets.txt').splitlines(),
        'keywords': [word.strip() for word in read('keywords.txt').split(',')],
    }


def main():
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument('apk', type=pathlib.Path)
    parser.add_argument('--notes', required=True, help='what changed, for the store page')
    parser.add_argument('--texts', action='store_true', help='replace the store texts with those in listing/')
    parser.add_argument('--submit', action='store_true', help="send the draft to Amazon's review")
    options = parser.parse_args()
    if not options.apk.is_file():
        parser.error(f'{options.apk} does not exist')
    names = ('AMAZON_APP_ID', 'AMAZON_CLIENT_ID', 'AMAZON_CLIENT_SECRET')
    missing = [name for name in names if not os.environ.get(name)]
    if missing:
        parser.error(f'set {", ".join(missing)} first')

    amazon = Amazon(*(os.environ[name] for name in names))
    draft = amazon.draft()
    uploaded = amazon.put_apk(draft, options.apk)
    print(f'Uploaded version {uploaded.get("versionCode", "?")}.')
    amazon.put_listing(draft, {**(read_texts() if options.texts else {}), 'recentChanges': options.notes})
    if options.submit:
        amazon.submit(draft)
        print("Sent to Amazon's review.")
    else:
        print('Saved as a draft. Look at it in the Developer Console and submit it there.')


if __name__ == '__main__':
    try:
        main()
    except AmazonError as problem:
        sys.exit(f'Stopped: {problem}')
