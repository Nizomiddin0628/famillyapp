"""Every answer says which API level this server has (X-Birga-Api), so an app newer than the
server can tell the people using it that the server has not been updated, instead of failing on
each change with no reason given. Raise API_LEVEL whenever the apps start to rely on something new.
"""
API_LEVEL = 3


class ApiLevelMiddleware:
    def __init__(self, get_response):
        self.get_response = get_response

    def __call__(self, request):
        response = self.get_response(request)
        response["X-Birga-Api"] = str(API_LEVEL)
        return response
