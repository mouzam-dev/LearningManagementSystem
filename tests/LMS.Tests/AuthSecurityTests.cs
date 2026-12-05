using System.IdentityModel.Tokens.Jwt;
using AutoMapper;
using FluentAssertions;
using LMS.Application.Auth;
using LMS.Application.Auth.Dtos;
using LMS.Domain.Entities;
using LMS.Infrastructure.Persistence;
using LMS.Infrastructure.Services.Auth;
using Microsoft.EntityFrameworkCore;
using Microsoft.Extensions.Configuration;
using Microsoft.Extensions.Logging.Abstractions;
using Moq;

namespace LMS.Tests;

public class AuthSecurityTests
{
    private static (AuthService Auth, ApplicationDbContext Db) Create()
    {
        var db = new ApplicationDbContext(new DbContextOptionsBuilder<ApplicationDbContext>()
            .UseInMemoryDatabase(Guid.NewGuid().ToString()).Options);
        var config = new ConfigurationBuilder().AddInMemoryCollection(new Dictionary<string, string?>
        {
            ["Jwt:Key"] = new string('k', 64),
            ["Jwt:Issuer"] = "test",
            ["Jwt:Audience"] = "test",
        }).Build();
        var mapper = new Mock<IMapper>();
        mapper.Setup(m => m.Map<UserDto>(It.IsAny<User>())).Returns(new UserDto());
        var auth = new AuthService(db, config, mapper.Object, Mock.Of<IAccountLifecycleService>(), NullLogger<AuthService>.Instance);
        return (auth, db);
    }

    private static RegisterRequest Req(string role) => new()
    {
        FirstName = "Test", LastName = "User", Email = $"{role.ToLowerInvariant()}@example.test",
        Password = "Passw0rdX", Role = role,
    };

    [Fact]
    public async Task Teacher_signup_waits_for_approval_and_cannot_log_in()
    {
        var (auth, db) = Create();

        var res = await auth.RegisterAsync(Req("Teacher"));

        res.Success.Should().BeTrue();
        res.AccessToken.Should().BeNullOrEmpty();
        (await db.Users.SingleAsync()).IsActive.Should().BeFalse();
        (await auth.LoginAsync(new LoginRequest { Email = "teacher@example.test", Password = "Passw0rdX" }))
            .Success.Should().BeFalse();
    }

    [Fact]
    public async Task Refresh_token_is_marked_so_the_api_rejects_it_as_an_access_token()
    {
        var (auth, _) = Create();

        var res = await auth.RegisterAsync(Req("Student"));

        var handler = new JwtSecurityTokenHandler();
        var access = handler.ReadJwtToken(res.AccessToken);
        var refresh = handler.ReadJwtToken(res.RefreshToken);
        access.Claims.Should().NotContain(c => c.Type == "token_use");
        refresh.Claims.Should().Contain(c => c.Type == "token_use" && c.Value == "refresh");
        access.IssuedAt.Should().BeCloseTo(DateTime.UtcNow, TimeSpan.FromMinutes(1));
    }
}
