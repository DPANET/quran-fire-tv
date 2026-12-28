"""Runs upload.py against a stand-in for Amazon on this computer."""
import contextlib
import http.server
import io
import json
import pathlib
import tempfile
import threading
import unittest

import upload


class Store(http.server.BaseHTTPRequestHandler):
    """Keeps one app, and is as strict about ETags as the real store."""

    def log_message(self, *_):
        pass

    def answer(self, body, code=200, etag=None):
        data = json.dumps(body).encode()
        self.send_response(code)
        if etag:
            self.send_header('ETag', etag)
        self.send_header('Content-Length', str(len(data)))
        self.end_headers()
        self.wfile.write(data)

    def handle_call(self):
        app = self.server.app
        body = self.rfile.read(int(self.headers.get('Content-Length') or 0))
        call = f'{self.command} {self.path.removeprefix("/api/appstore/v1/applications/app/edits") or "/"}'
        app['calls'].append(call)
        if self.path == '/auth/o2/token':
            good = b'client_secret=secret' in body
            return self.answer({'access_token': 'token'} if good else {'error': 'invalid_client'}, 200 if good else 401)
        if self.headers.get('Authorization') != 'Bearer token':
            return self.answer({}, 403)
        if self.command != 'GET' and call != 'POST /' and 'upload' not in call and self.headers.get('If-Match') != 'tag':
            return self.answer({}, 412)
        if call == 'GET /':
            return self.answer({'id': 'draft'} if app['open'] else {})
        if call == 'POST /':
            return self.answer({'id': 'draft'}, 412 if app['in_review'] else 200)
        if call == 'GET /draft/apks':
            return self.answer(app['apks'])
        if call.endswith(('/replace', '/upload')):
            app['file'] = body
            return self.answer({'versionCode': 10001})
        if 'listings' in call and self.command == 'PUT':
            app['listing'] = json.loads(body)
            return self.answer({})
        if 'listings' in call:
            return self.answer(app['listing'], etag='tag')
        return self.answer({}, etag='tag')

    do_GET = do_POST = do_PUT = handle_call


class UploadTest(unittest.TestCase):
    def setUp(self):
        self.server = http.server.ThreadingHTTPServer(('127.0.0.1', 0), Store)
        self.app = self.server.app = {
            'calls': [], 'open': False, 'in_review': False, 'apks': [{'id': 'one'}], 'file': None,
            'listing': {'language': 'en_US', 'title': 'Old', 'shortDescription': '', 'fullDescription': '',
                        'featureBullets': [], 'keywords': [], 'recentChanges': None},
        }
        threading.Thread(target=self.server.serve_forever, daemon=True).start()
        self.address = f'http://127.0.0.1:{self.server.server_port}'
        with tempfile.NamedTemporaryFile(delete=False) as file:
            file.write(b'apk')
        self.apk = pathlib.Path(file.name)
        self.addCleanup(self.apk.unlink)
        self.addCleanup(self.server.server_close)
        self.addCleanup(self.server.shutdown)

    def connect(self, secret='secret'):
        return upload.Amazon('app', 'id', secret, self.address, self.address)

    def test_replaces_the_file_and_changes_only_the_notes(self):
        amazon = self.connect()
        draft = amazon.draft()
        self.assertEqual(amazon.put_apk(draft, self.apk)['versionCode'], 10001)
        amazon.put_listing(draft, {'recentChanges': 'New'})
        self.assertEqual(self.app['file'], b'apk')
        self.assertIn('PUT /draft/apks/one/replace', self.app['calls'])
        self.assertEqual((self.app['listing']['title'], self.app['listing']['recentChanges']), ('Old', 'New'))
        self.assertFalse([call for call in self.app['calls'] if 'commit' in call])

    def test_submits_only_when_asked(self):
        amazon = self.connect()
        amazon.submit(amazon.draft())
        self.assertEqual(self.app['calls'][-1], 'POST /draft/commit')

    def test_uses_the_open_draft(self):
        self.app['open'] = True
        with contextlib.redirect_stdout(io.StringIO()):
            self.assertEqual(self.connect().draft(), 'draft')
        self.assertNotIn('POST /', self.app['calls'])

    def test_says_why_it_stopped_without_the_secret(self):
        with self.assertRaisesRegex(upload.AmazonError, 'invalid_client') as stopped:
            self.connect('wrong-secret')
        self.assertNotIn('wrong-secret', str(stopped.exception))
        self.app['in_review'] = True
        with self.assertRaisesRegex(upload.AmazonError, 'in review'):
            self.connect().draft()

    def test_several_files_are_left_alone(self):
        self.app['apks'].append({'id': 'two'})
        with self.assertRaisesRegex(upload.AmazonError, 'more than one'):
            self.connect().put_apk('draft', self.apk)
        self.assertIsNone(self.app['file'])

    def test_texts_fit_the_store(self):
        texts = upload.read_texts()
        self.connect().put_listing('draft', texts)
        self.assertLessEqual(len(texts['shortDescription']), 200)
        self.assertLessEqual(len(texts['fullDescription']), 4000)
        self.assertIn(len(texts['featureBullets']), range(3, 6))


if __name__ == '__main__':
    unittest.main()
